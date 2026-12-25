// Blockpilot (github.com/sparten11740/mc-blockpilot) as the play tests reach it: scripts of commands sent through the
// launcher a node's dev client writes, and their replies.
import { spawnSync } from "node:child_process";
import { existsSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { runDir, shellScript } from "./nodes.mjs";

// How long a reply may take, in seconds.
export const REPLY_SECONDS = 60;

/** The game could not be started or reached: a node fails as a whole, not check by check. */
export class GameGone extends Error {}

function launcher(node) {
  return join(runDir(node), "blockpilot", "blockpilot");
}

/** The process of a node's game that answers, as Blockpilot noted it when the game started. */
export function gamePid(node) {
  return JSON.parse(readFileSync(join(runDir(node), "blockpilot", "endpoint.json"), "utf8")).pid;
}

/** Runs a script of Blockpilot commands on a node's client; its replies, one per command, and the game's events. */
function reply(node, script, seconds = REPLY_SECONDS) {
  const done = spawnSync(...shellScript(launcher(node), ["--json", "--timeout", String(seconds), script]),
    { encoding: "utf8", maxBuffer: 1 << 28 });
  if (done.status === 2 || done.error || !done.stdout.trim()) {
    throw new GameGone(`could not reach the game: ${done.stderr || done.error}`);
  }
  return JSON.parse(done.stdout);
}

/** Runs a script of Blockpilot commands on a node's client; its replies, one per command. */
export function send(node, script, seconds) {
  return reply(node, script, seconds).results;
}

/** Runs a script that must answer ok throughout; the last reply. */
export function must(node, script, seconds) {
  return mustAll(node, script, seconds).at(-1);
}

/** Runs a script that must answer ok throughout; every reply, a step each. */
export function mustAll(node, script, seconds) {
  return okThroughout(script, send(node, script, seconds));
}

/** Runs a script that must answer ok throughout; the lines the chat window showed meanwhile, client commands' too. */
export function mustHear(node, script, seconds) {
  const { results, events } = reply(node, script, seconds);
  okThroughout(script, results);
  return (events ?? []).filter((event) => event.event === "chat").map((event) => event.text);
}

/** A script's replies, thrown as an error where one step failed. */
function okThroughout(script, replies) {
  const failed = replies.find((step) => step.ok === false);
  if (failed) {
    throw new Error(`${script}: ${failed.err} ${failed.arg ?? ""}`);
  }
  return replies;
}

/** Quits a node's client, which saves the world and waits for the game to exit, its reply maybe cut off. */
export function closeGame(node) {
  try {
    send(node, "quit");
  } catch (error) {
    if (!(error instanceof GameGone || error instanceof SyntaxError)) {
      throw error;
    }
  }
}

/** Whether a client answers, even if its render thread is busy. */
export function answers(node) {
  return existsSync(launcher(node))
    && spawnSync(...shellScript(launcher(node), ["--json", "status"]), { encoding: "utf8" }).status !== 2;
}

/**
 * Whether the new client can run actions. A status query can answer before the first tick. During shader warm-up
 * Blockpilot's watchdog can also interrupt the switch to JSON, leaving only a text terminator and a zero exit code.
 */
export function ready(node) {
  if (!existsSync(launcher(node))) {
    return false;
  }
  const args = ["--json", "--wait-ready", "5", "wait 1t"];
  const { status, stdout } = spawnSync(...shellScript(launcher(node), args), { encoding: "utf8" });
  try {
    return status === 0 && JSON.parse(stdout).results?.[0]?.ok === true;
  } catch (error) {
    if (error instanceof SyntaxError) {
      return false;
    }
    throw error;
  }
}
