// Blockpilot (github.com/sparten11740/mc-blockpilot) as the play tests reach it: scripts of commands sent through the
// launcher a node's dev client writes, and their replies.
import { spawnSync } from "node:child_process";
import { existsSync } from "node:fs";
import { join } from "node:path";
import { runDir } from "./nodes.mjs";

// How long a reply may take, in seconds.
export const REPLY_SECONDS = 60;

/** The game could not be started or reached: a node fails as a whole, not check by check. */
export class GameGone extends Error {}

export function launcher(node) {
  return join(runDir(node), "blockpilot", "blockpilot");
}

/** Runs a script of Blockpilot commands on a node's client; its replies, one per command, and the game's events. */
function reply(node, script, seconds = REPLY_SECONDS) {
  const done = spawnSync(launcher(node), ["--json", "--timeout", String(seconds), script],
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

/** Whether a node's client answers now. */
export function answers(node) {
  return existsSync(launcher(node))
    && spawnSync(launcher(node), ["--json", "status"], { encoding: "utf8" }).status !== 2;
}
