package dev.luminel.checks;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.luminel.checks.CommitMessage.Broken;
import dev.luminel.checks.CommitMessage.MessageRule;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Each rule of a commit message's fires on the line of the mistake planted for it; a message of the form passes. */
class CommitMessageTest {
    private static final String TRAILERS = """
        Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
        Claude-Session: https://claude.ai/code/session_01JgEJTnSr1atxxgP1oegpRa
        """;
    private static final String BODY = "\n\nThe body says what changed and why, wrapped within 120 columns.\n\n";
    /** A line of 121 columns. */
    private static final String WIDE = "a" + ".".repeat(119) + "z";

    /** Each planted message and where its mistakes are found, {@code line: rule}, in order. */
    private static final Map<String, List<String>> PLANTED = planted();

    private static Map<String, List<String>> planted() {
        Map<String, List<String>> planted = new LinkedHashMap<>();
        planted.put("Shade the second pass at half the resolution" + BODY + TRAILERS, List.of("1: subject"));
        planted.put("feat(render) shade the second pass" + BODY + TRAILERS, List.of("1: subject"));
        planted.put("feat(Render): shade the second pass" + BODY + TRAILERS, List.of("1: subject"));
        planted.put("wip: shade the second pass" + BODY + TRAILERS, List.of("1: subject"));
        planted.put("feat(render):shade the second pass" + BODY + TRAILERS, List.of("1: subject"));
        planted.put("Merge the half resolution work" + BODY + TRAILERS, List.of("1: subject"));
        planted.put("feat(render): shade it\nThe body at once.\n\n" + TRAILERS, List.of("2: blank-line"));
        planted.put("feat(render): shade it\n\n" + TRAILERS, List.of("3: body"));
        planted.put("feat(render): shade it\n\n" + WIDE + "\n\n" + TRAILERS, List.of("3: message-width"));
        planted.put("feat(render): " + WIDE + BODY + TRAILERS, List.of("1: message-width"));
        planted.put("feat(render): shade it" + BODY + TRAILERS + "\nA line after them.\n",
            List.of("5: trailers", "6: trailers"));
        planted.put("feat(render): shade it\n\nThe body.\n" + TRAILERS, List.of("4: trailers", "5: trailers"));
        planted.put("feat(render): shade it" + BODY + "Co-Authored-By: A Person <a@example.com>\n"
            + "Claude-Session: https://claude.ai/code/session_01JgEJTnSr1atxxgP1oegpRa\n", List.of("6: trailers"));
        planted.put("feat(render): shade it" + BODY + TRAILERS.lines().findFirst().orElseThrow() + "\n",
            List.of("5: trailers"));
        planted.put("feat(render): shade it" + BODY + TRAILERS.replace("Co-Authored-By", "Co-authored-by"),
            List.of("5: trailers"));
        planted.put("feat(render): shade it" + BODY + TRAILERS.replace("claude.ai/code/", "example.com/"),
            List.of("6: trailers"));
        planted.put("feat(render): shade it\n", List.of("1: body"));
        planted.put("docs: a hand-made note\n\nSigned-off-by: Jan W <jan@example.com>\n", List.of("3: body"));
        return planted;
    }

    @Test
    void aMessageOfTheRepositorysFormPasses() {
        assertEquals(List.of(), found("feat(render): shade the second pass at half the resolution from 26.2 too"
            + BODY + TRAILERS));
        assertEquals(List.of(), found("revert: feat(render): slabs stop light at their full faces" + BODY
            + TRAILERS.replace("Opus 5.5", "Sonnet 5").replace("01JgEJTnSr1atxxgP1oegpRa", "01Other")));
        assertEquals(List.of(), found("refactor!: one light shader body for every tree" + BODY + TRAILERS));
    }

    @Test
    void aMessageWrittenByHandNeedsNoTrailersAndOthersMayStandBesideThem() {
        assertEquals(List.of(), found("docs: a hand-made note\n\nWritten by hand, with nobody's session to name.\n"));
        assertEquals(List.of(), found("docs: a hand-made note" + BODY + "Co-Authored-By: A Person <a@example.com>\n"
            + "Signed-off-by: Jan W <jan@example.com>\n"));
        assertEquals(List.of(), found("feat(render): shade it" + BODY + TRAILERS
            + "Signed-off-by: Jan W <jan@example.com>\n"));
        assertEquals(List.of(), found("fix(render): keep the fade\n\nNote: the lights fade over three ticks now.\n"));
    }

    @Test
    void theLineGitCherryPickAddsStandsAmongTheTrailers() {
        assertEquals(List.of(), found("feat(render): shade it" + BODY + TRAILERS
            + "(cherry picked from commit 629d50aafd66abae656a6722f06712070370e5e5)\n"));
    }

    @Test
    void gitsOwnSubjectsForAMergeOrARevertPassAsGitWritesThem() {
        for (String merge : List.of("Merge branch 'side'", "Merge branch 'main' of github.com:owner/repo into side",
            "Merge remote-tracking branch 'origin/main'", "Merge branches 'a' and 'b'", "Merge tag 'v1.0'",
            "Merge commit '629d50aafd66abae656a6722f06712070370e5e5'", "Merge HEAD, branch 'main' of ../other",
            "Merge ../other", "Merge /a path/with spaces/other into side", "Merge https://example.com/owner/repo")) {
            assertEquals(List.of(), found(merge + "\n"), merge);
        }
        assertEquals(List.of(), found("Merge branch 'clash'\n\n# Conflicts:\n#\tKept.java\n#\n"
            + "# It looks like you may be committing a merge.\n"));
        String revert = "Revert \"feat(render): " + WIDE + "\"\n\nThis reverts commit "
            + "629d50aafd66abae656a6722f06712070370e5e5.\n";
        assertEquals(List.of(), found(revert));
        assertEquals(List.of(), found("Reapply \"" + revert.substring("Revert \"".length())));
    }

    @Test
    void eachPlantedMistakeIsFoundOnItsLine() {
        for (Map.Entry<String, List<String>> message : PLANTED.entrySet()) {
            assertEquals(message.getValue(), found(message.getKey()), message.getKey());
        }
    }

    @Test
    void everyRuleHasAPlantedMistake() {
        Set<String> planted = PLANTED.values().stream().flatMap(List::stream)
            .map(where -> where.substring(where.indexOf(' ') + 1)).collect(Collectors.toCollection(TreeSet::new));
        Set<String> rules = Stream.of(MessageRule.values()).map(MessageRule::id)
            .collect(Collectors.toCollection(TreeSet::new));
        assertEquals(rules, planted);
    }

    @Test
    void gitsCommentsAndAllBelowItsScissorsAreLeftOut() {
        String edited = """
            # Please enter the commit message for your changes.
            feat(render): shade the second pass
            # Lines starting with '#' are left out.
            """ + BODY + TRAILERS + """
            # ------------------------ >8 ------------------------
            # Do not modify or remove the line above.
            diff --git a/Wide.java b/Wide.java
            """ + WIDE + "\n";
        assertEquals(List.of(), found(edited));
    }

    @Test
    void anotherCommentCharacterIsLeftOutInstead() {
        String edited = "; a comment\nfeat(render): shade it" + BODY + TRAILERS + "; ------------------------ >8 "
            + "------------------------\n" + WIDE + "\n";
        assertEquals(List.of(), CommitMessage.check(edited, ";").stream().map(Broken::where).toList());
        assertEquals(List.of("1: subject", "2: blank-line"), CommitMessage.check("# a comment\n" + edited, ";")
            .stream().map(Broken::where).toList());
        assertEquals(List.of(), CommitMessage.check(edited.replace(";", "//"), "//").stream().map(Broken::where)
            .toList());
    }

    @Test
    void theCommentCharacterGitChoseItselfIsFoundInItsHelp() {
        String help = "\n; Please enter the commit message for your changes. Lines starting\n"
            + "; with ';' will be ignored, and an empty message aborts the commit.\n;\n; On branch main\n";
        String edited = "feat(render): shade it\n\n#3 of the lights fade now." + BODY + TRAILERS + help;
        assertEquals(";", CommitMessage.comment("auto", edited));
        assertEquals(List.of(), CommitMessage.check(edited, CommitMessage.comment("auto", edited)).stream()
            .map(Broken::where).toList());
        assertEquals("@", CommitMessage.comment("auto", "feat: x\n@ ------------------------ >8 "
            + "------------------------\n"));
        assertEquals("#", CommitMessage.comment("auto", "feat(render): shade it" + BODY + TRAILERS));
        assertEquals(";", CommitMessage.comment("AUTO", edited));
        assertEquals(";", CommitMessage.comment("auto", "feat(render): shade it\n\n#3 of the lights fade now.\n"));
        assertEquals("#", CommitMessage.comment("", edited));
        assertEquals("//", CommitMessage.comment("//", edited));
    }

    private static List<String> found(String message) {
        return CommitMessage.check(message, "#").stream().map(Broken::where).toList();
    }
}
