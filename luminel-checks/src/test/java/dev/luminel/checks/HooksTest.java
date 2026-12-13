package dev.luminel.checks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The git hooks in {@code .githooks}, run by git in a repository of their own beside the checks' sources: a commit
 * breaking a rule in what it commits is refused, staged or not, a commit message out of form is refused, and a push
 * builds each commit once, through the gate, and is refused where the build could not read what it pushes.
 */
class HooksTest {
    private static final Path ROOT = Path.of(System.getProperty("luminel.root"));
    private static final Path WORK = Path.of(System.getProperty("luminel.hooksWork"));
    private static final String CLASS = "luminel/src/main/java/dev/luminel/render/Kept.java";
    private static final String NOTES = "notes.txt";
    private static final String KEPT = """
        package dev.luminel.render;

        /** A class of the shared tree's, %s. */
        final class Kept {
        }
        """;
    private static final String MESSAGE = """
        feat(render): a class kept

        Committed to see the hooks hold what is staged.

        Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
        Claude-Session: https://claude.ai/code/session_01JgEJTnSr1atxxgP1oegpRa
        """;
    /**
     * Stands in for Gradle: reads a file at HEAD from a subproject's folder, as the API dump's check does, notes the
     * run, and writes the file LUMINEL_HOOKS_CHANGE names, as an edit made while the build runs.
     */
    private static final String GRADLEW = """
        #!/bin/sh
        set -eu
        cd api
        git show HEAD:./signatures.api > /dev/null
        echo build >> "$LUMINEL_HOOKS_LOG"
        [ -z "${LUMINEL_HOOKS_CHANGE:-}" ] || echo changed > "../$LUMINEL_HOOKS_CHANGE"
        """;
    /** Stands in for the audit of the jars, noting the run. */
    private static final String AUDIT = """
        import { appendFileSync } from "node:fs";
        appendFileSync(process.env.LUMINEL_HOOKS_LOG, "audit\\n");
        """;
    /** What a git command answered: its exit status and everything it printed. */
    private record Answer(int status, String output) {
    }

    private static final Path REPO = WORK.resolve("repo");
    /** The repository pushed to. */
    private static final Path REMOTE = WORK.resolve("remote.git");
    /** Where the stand-ins for Gradle and the audit note their runs. */
    private static final Path LOG = WORK.resolve("hooks.log");
    /** Where the repository keeps the worktrees of agents, as the root's .gitignore leaves them out. */
    private static final String AGENTS_WORKTREE = ".claude/worktrees/agent";
    /** The first commit, every rule kept, which each test starts from. */
    private static String first;
    private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");
    /** The shell Git runs the hooks with, even where Windows only puts git.exe on the path. */
    private static String shell = "sh";

    @BeforeAll
    static void repository() throws IOException, InterruptedException {
        clear(REPO);
        copy(ROOT.resolve(".githooks"), REPO.resolve(".githooks"));
        copy(ROOT.resolve("luminel-checks/src/main/java"), REPO.resolve("luminel-checks/src/main/java"));
        Files.copy(ROOT.resolve(".gitignore"), REPO.resolve(".gitignore"));
        write("gradlew", GRADLEW);
        REPO.resolve("gradlew").toFile().setExecutable(true);
        write("tools/audit.mjs", AUDIT);
        write("api/signatures.api", "the API's signatures\n");
        git("init", "-q");
        if (WINDOWS) {
            shell = Path.of(git("--exec-path").output().strip(), "../../../bin/sh.exe").normalize().toString();
        }
        git("config", "core.hooksPath", ".githooks");
        git("config", "user.name", "Hooks Test");
        git("config", "user.email", "hooks@example.com");
        write(CLASS, KEPT.formatted("within its width"));
        git("add", "-A");
        assertEquals(0, commit(MESSAGE).status(), "a commit keeping every rule");
        first = git("rev-parse", "HEAD").output().strip();
        git("remote", "add", "origin", REMOTE.toString());
    }

    @BeforeEach
    void fromTheFirstCommit() throws IOException, InterruptedException {
        git("reset", "-q", "--hard", first);
        git("clean", "-q", "-f", "-d", "-x");
        clear(REPO.resolve(".claude"));
        git("worktree", "prune");
        Files.deleteIfExists(REPO.resolve(".git/luminel-gate-passed"));
        clear(REMOTE);
        git("init", "-q", "--bare", REMOTE.toString());
        Files.deleteIfExists(LOG);
    }

    @Test
    void aCommitBreakingARuleInWhatIsStagedIsRefusedThoughTheFixWaitsUnstaged() throws Exception {
        write(CLASS, KEPT.formatted("its line drawn on " + "and on ".repeat(14) + "past the width"));
        git("add", CLASS);
        write(CLASS, KEPT.formatted("its line fixed but not staged"));
        Answer refused = commit(MESSAGE);
        assertNotEquals(0, refused.status(), refused.output());
        assertTrue(refused.output().contains(CLASS + ":3: line-width"), refused.output());
        git("add", CLASS);
        assertEquals(0, commit(MESSAGE).status(), "the fix staged");
    }

    @Test
    void aCommitOfEveryChangeOrOfAPathIsHeldToWhatItCommitsThoughNothingIsStaged() throws Exception {
        write(CLASS, KEPT.formatted("its line drawn on " + "and on ".repeat(14) + "past the width"));
        for (List<String> command : List.of(List.of("git", "commit", "-q", "-a", "-m", MESSAGE),
            List.of("git", "commit", "-q", "-m", MESSAGE, "--", CLASS))) {
            Answer refused = run(command);
            assertNotEquals(0, refused.status(), command + "\n" + refused.output());
            assertTrue(refused.output().contains(CLASS + ":3: line-width"), command + "\n" + refused.output());
        }
    }

    @Test
    void aCommitMessageOutOfFormIsRefused() throws Exception {
        Answer refused = run(List.of("git", "commit", "-q", "--allow-empty", "-m", "Keep a class"));
        assertNotEquals(0, refused.status(), refused.output());
        assertTrue(refused.output().contains("line 1: subject"), refused.output());
        assertTrue(refused.output().contains("line 1: body"), refused.output());
        assertEquals(0, run(List.of("git", "commit", "-q", "--allow-empty", "-m", MESSAGE)).status());
    }

    @Test
    void aMessageEditedWithCommentsOfAnotherCharacterOrStringPasses() throws Exception {
        Path message = WORK.resolve("message.txt");
        Files.writeString(message, MESSAGE.replace("Committed to see", "#3 committed to see"));
        List<List<String>> settings = new ArrayList<>(List.of(List.of("-c", "core.commentChar=auto"),
            List.of("-c", "core.commentChar=AUTO"),
            List.of("-c", "core.commentChar=auto", "-c", "commit.status=false")));
        if (gitAtLeast(2, 45)) {
            settings.add(List.of("-c", "core.commentString=//"));
        }
        for (List<String> setting : settings) {
            List<String> command = new ArrayList<>(List.of("git"));
            command.addAll(setting);
            command.addAll(List.of("commit", "-q", "--allow-empty", "-e", "-F", message.toString()));
            Answer answer = run(command);
            assertEquals(0, answer.status(), setting + "\n" + answer.output());
        }
    }

    @Test
    void gitsOwnMergesAndRevertsPassAsGitWritesThem() throws Exception {
        write(NOTES, "a note to revert\n");
        git("add", NOTES);
        git("commit", "-q", "-m", MESSAGE);
        git("revert", "--no-commit", "HEAD");
        git("commit", "-q");
        Path upstream = WORK.resolve("upstream");
        clear(upstream);
        git("clone", "-q", ".", upstream.toString());
        git("-C", upstream.toString(), "-c", "user.name=Upstream", "-c", "user.email=upstream@example.com", "commit",
            "-q", "--allow-empty", "-m", "a change upstream, in a clone without the hooks");
        git("branch", "side");
        git("branch", "clash");
        commitOn("side", KEPT.formatted("changed on a side branch"));
        commitOn("clash", KEPT.formatted("changed where it clashes"));
        git("merge", "--no-ff", "--no-edit", "side");
        assertNotEquals(0, run(List.of("git", "merge", "clash")).status(), "a merge left to conclude by hand");
        write(CLASS, KEPT.formatted("its clash settled"));
        git("add", CLASS);
        git("commit", "-q");
        git("pull", "-q", "--no-rebase", "--no-edit", upstream.toString());
        assertTrue(git("log", "-1", "--format=%s").output().startsWith("Merge " + upstream));
    }

    @Test
    void theCheckerTakesItsJdkFromJavaHomeThenGradleThenThePathButNeverTheFolderItRunsIn() throws Exception {
        Path ran = WORK.resolve("javac-ran");
        Files.deleteIfExists(ran);
        String javac = "#!/bin/sh\necho ran >> '" + ran + "'\necho 'javac 99'\n";
        write("javac", javac);
        REPO.resolve("javac").toFile().setExecutable(true);
        Path onPath = WORK.resolve("javac-on-path/javac");
        clear(onPath.getParent());
        Files.createDirectories(onPath.getParent());
        Files.writeString(onPath, javac);
        onPath.toFile().setExecutable(true);
        Path gradleHome = WORK.resolve("gradle-home");
        clear(gradleHome);
        Files.createDirectories(gradleHome.resolve("jdks/fetched"));
        String tools = toolsWithoutJava();
        List<String> rules = List.of(shell, "-c", "PATH=$TOOLS; . .githooks/checker", "sh", "RepoChecks", "--rules");
        Answer none = run(rules, "", Map.of("JAVA_HOME", "", "GRADLE_USER_HOME", gradleHome.toString(),
            "TOOLS", ":" + tools));
        assertNotEquals(0, none.status(), none.output());
        assertTrue(none.output().contains("no JDK of release 21 or later found"), none.output());
        assertFalse(Files.exists(ran), "a javac in the folder the checker runs in, which an empty entry names");
        Path bin = Files.createDirectories(gradleHome.resolve("jdks/fetched/jdk/bin"));
        for (String tool : List.of("java", "javac")) {
            Path real = Path.of(System.getProperty("java.home"), "bin", tool);
            Path link = bin.resolve(tool);
            Files.writeString(link, "#!/bin/sh\nexec '" + real + "' \"$@\"\n");
            link.toFile().setExecutable(true);
        }
        String path = REPO.relativize(onPath.getParent()).toString().replace('\\', '/');
        Answer gradles = run(rules, "", Map.of("JAVA_HOME", "", "GRADLE_USER_HOME", gradleHome.toString(),
            "TOOLS", path + ":" + tools));
        assertEquals(0, gradles.status(), gradles.output());
        assertFalse(Files.exists(ran), "the PATH's javac, though Gradle's toolchains hold a JDK");
        Path gradlesFake = gradleHome.resolve("jdks/fake/jdk/bin/javac");
        Files.createDirectories(gradlesFake.getParent());
        Files.writeString(gradlesFake, javac);
        gradlesFake.toFile().setExecutable(true);
        Answer javaHomes = run(rules, "", Map.of("GRADLE_USER_HOME", gradleHome.toString(), "TOOLS", tools));
        assertEquals(0, javaHomes.status(), javaHomes.output());
        assertFalse(Files.exists(ran), "a JDK of Gradle's, though JAVA_HOME names one");
    }

    @Test
    void aPushFromACheckoutHoldingTheWorktreesOfAgentsBuildsIt() throws Exception {
        git("worktree", "add", "-q", "-B", "agent", AGENTS_WORKTREE);
        Answer pushed = run(List.of("git", "push", "-q", "origin", "HEAD:refs/heads/main"));
        assertEquals(0, pushed.status(), pushed.output());
        assertEquals(List.of("build", "audit"), Files.readAllLines(LOG));
    }

    @Test
    void aPushFromAnAgentsWorktreeBuildsThatWorktreeWithGitFindingItAfresh() throws Exception {
        git("worktree", "add", "-q", "-B", "agent", AGENTS_WORKTREE);
        Answer pushed = run(List.of("git", "-C", AGENTS_WORKTREE, "push", "-q", "origin", "agent"));
        assertEquals(0, pushed.status(), pushed.output());
        assertEquals(List.of("build", "audit"), Files.readAllLines(LOG));
    }

    @Test
    void theGateBuildsACommitOnceWhetherRunByHandOrByAPush() throws Exception {
        Answer gated = run(List.of(shell, ".githooks/gate"));
        assertEquals(0, gated.status(), gated.output());
        assertEquals(List.of("build", "audit"), Files.readAllLines(LOG));
        Answer passed = prePush("refs/heads/main " + first + " refs/heads/main " + "0".repeat(40));
        assertEquals(0, passed.status(), passed.output());
        assertEquals(List.of("build", "audit"), Files.readAllLines(LOG), "a commit the gate passed built again");
        assertEquals(0, run(List.of("git", "commit", "-q", "--allow-empty", "-m", MESSAGE)).status());
        String head = git("rev-parse", "HEAD").output().strip();
        Answer gatedByPush = prePush("refs/heads/main " + head + " refs/heads/main " + first);
        assertEquals(0, gatedByPush.status(), gatedByPush.output());
        assertEquals(List.of("build", "audit", "build", "audit"), Files.readAllLines(LOG));
        assertEquals(0, prePush("refs/heads/main " + head + " refs/heads/main " + first).status());
        assertTrue(run(List.of(shell, ".githooks/gate")).output().contains(head + " passed already"));
        assertEquals(4, Files.readAllLines(LOG).size(), "a commit the push put through the gate built again");
    }

    @Test
    void theGateRunByGitInAnAgentsWorktreeBuildsThatWorktree() throws Exception {
        git("worktree", "add", "-q", "-B", "agent", AGENTS_WORKTREE);
        Answer gated = run(List.of("git", "-C", AGENTS_WORKTREE, "-c", "alias.gate=!sh .githooks/gate", "gate"));
        assertEquals(0, gated.status(), gated.output());
        assertEquals(List.of("build", "audit"), Files.readAllLines(LOG));
    }

    @Test
    void theGateRemembersEveryCommitItPassedAndNoneTheTreeChangedUnder() throws Exception {
        Answer changed = run(List.of(shell, ".githooks/gate"), "", Map.of("LUMINEL_HOOKS_CHANGE", "changed.txt"));
        assertNotEquals(0, changed.status(), changed.output());
        assertTrue(changed.output().contains("changed while it was built"), changed.output());
        Files.delete(REPO.resolve("changed.txt"));
        assertEquals(0, run(List.of(shell, ".githooks/gate")).status());
        assertEquals(4, Files.readAllLines(LOG).size(), "a commit the tree changed under recorded as passed");
        assertEquals(0, run(List.of("git", "commit", "-q", "--allow-empty", "-m", MESSAGE)).status());
        String head = git("rev-parse", "HEAD").output().strip();
        assertEquals(0, run(List.of(shell, ".githooks/gate")).status());
        Answer older = prePush("refs/heads/main " + first + " refs/heads/main " + "0".repeat(40));
        assertEquals(0, older.status(), older.output());
        assertEquals(6, Files.readAllLines(LOG).size(), "a commit the gate passed before the last built again");
        String unbuilt = git("commit-tree", head + "^{tree}", "-p", head, "-m", "never built").output().strip();
        Answer refused = prePush("refs/heads/main " + unbuilt + " refs/heads/main " + head);
        assertNotEquals(0, refused.status(), refused.output());
        assertTrue(refused.output().contains("not the commit checked out"), refused.output());
    }

    @Test
    void aPushIsRefusedWhereTheBuildCouldNotReadWhatItPushes() throws Exception {
        assertEquals(0, run(List.of("git", "commit", "-q", "--allow-empty", "-m", MESSAGE)).status());
        Answer older = prePush("refs/heads/main " + first + " refs/heads/main " + "0".repeat(40));
        assertNotEquals(0, older.status(), older.output());
        assertTrue(older.output().contains("not the commit checked out"), older.output());
        String head = git("rev-parse", "HEAD").output().strip();
        write(CLASS, KEPT.formatted("changed beside the commit"));
        Answer changed = prePush("refs/heads/main " + head + " refs/heads/main " + first);
        assertNotEquals(0, changed.status(), changed.output());
        assertTrue(changed.output().contains("changes the build would read"), changed.output());
        assertEquals(0, prePush("(delete) " + "0".repeat(40) + " refs/heads/gone " + first).status(),
            "a branch deleted, nothing built");
    }

    /** A shell path with the tools the checker calls but no JDK. Git for Windows supplies its own Unix tools. */
    private static String toolsWithoutJava() throws IOException {
        if (WINDOWS) {
            return "/mingw64/bin:/usr/bin";
        }
        Path tools = WORK.resolve("tools");
        clear(tools);
        Files.createDirectories(tools);
        for (String tool : List.of("git", "sed", "dirname", "find", "mktemp", "mkdir", "mv", "rm", "uname")) {
            Optional<Path> found = Stream.of(System.getenv("PATH").split(":")).filter(folder -> !folder.isEmpty())
                .map(folder -> Path.of(folder, tool)).filter(Files::isExecutable).findFirst();
            if (found.isPresent()) {
                Files.createSymbolicLink(tools.resolve(tool), found.get());
            }
        }
        return tools.toString();
    }

    /** Whether git is of this version or later. */
    private static boolean gitAtLeast(int major, int minor) throws IOException, InterruptedException {
        Matcher version = Pattern.compile("git version (\\d+)\\.(\\d+)").matcher(git("version").output());
        return version.find() && Integer.parseInt(version.group(1)) * 1000 + Integer.parseInt(version.group(2))
            >= major * 1000 + minor;
    }

    /** Commits the class as given on a branch through the hooks, and comes back to the branch checked out. */
    private static void commitOn(String branch, String kept) throws IOException, InterruptedException {
        git("checkout", "-q", branch);
        write(CLASS, kept);
        git("commit", "-q", "-a", "-m", MESSAGE);
        git("checkout", "-q", "-");
    }

    private static Answer commit(String message) throws IOException, InterruptedException {
        return run(List.of("git", "commit", "-q", "-m", message));
    }

    /** Runs the pre-push hook as git does, handing it a line of what is pushed. */
    private static Answer prePush(String refs) throws IOException, InterruptedException {
        return run(List.of(shell, ".githooks/pre-push", "origin", "https://example.com/repo.git"), refs + "\n");
    }

    private static Answer git(String... arguments) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        Answer answer = run(command);
        assertEquals(0, answer.status(), answer.output());
        return answer;
    }

    private static Answer run(List<String> command) throws IOException, InterruptedException {
        return run(command, "");
    }

    private static Answer run(List<String> command, String input) throws IOException, InterruptedException {
        return run(command, input, Map.of());
    }

    /**
     * Runs a command in the repository, git told of nothing but it: no outer repository, user or system config; the
     * variables given set last.
     */
    private static Answer run(List<String> command, String input, Map<String, String> set)
        throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(command).directory(REPO.toFile()).redirectErrorStream(true);
        Map<String, String> environment = builder.environment();
        environment.keySet().removeIf(name -> name.startsWith("GIT_"));
        environment.put("GIT_CONFIG_NOSYSTEM", "1");
        environment.put("GIT_CONFIG_GLOBAL", WORK.resolve("no-global-config").toString());
        environment.put("JAVA_HOME", System.getProperty("java.home"));
        environment.put("GIT_EDITOR", "true");
        environment.put("LUMINEL_HOOKS_LOG", LOG.toString());
        environment.putAll(set);
        Process process = builder.start();
        process.getOutputStream().write(input.getBytes(StandardCharsets.UTF_8));
        process.getOutputStream().close();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Answer(process.waitFor(), output);
    }

    private static void write(String path, String text) throws IOException {
        Files.createDirectories(REPO.resolve(path).getParent());
        Files.writeString(REPO.resolve(path), text);
    }

    private static void copy(Path from, Path to) throws IOException {
        try (Stream<Path> paths = Files.walk(from)) {
            for (Path path : paths.toList()) {
                Path target = to.resolve(from.relativize(path).toString());
                Files.createDirectories(Files.isDirectory(path) ? target : target.getParent());
                copyFile(path, target);
            }
        }
    }

    private static void copyFile(Path path, Path target) throws IOException {
        if (Files.isRegularFile(path)) {
            Files.copy(path, target);
            target.toFile().setExecutable(path.toFile().canExecute());
        }
    }

    private static void clear(Path folder) throws IOException {
        if (!Files.exists(folder)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(folder)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                // Windows refuses to delete the read-only objects Git writes in the test repository.
                if (WINDOWS && Files.isRegularFile(path)) {
                    path.toFile().setWritable(true);
                }
                Files.delete(path);
            }
        }
    }
}
