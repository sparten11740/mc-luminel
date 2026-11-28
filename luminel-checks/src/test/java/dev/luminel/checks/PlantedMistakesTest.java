package dev.luminel.checks;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Every rule of the repository's fires on the mistakes planted for it and nowhere else: each planted line in
 * {@code planted/} names the rules it breaks ({@code planted: rule, rule}), and beside them stand what the rules allow.
 */
class PlantedMistakesTest {
    /** A planted line's mark: the rules it breaks. */
    private static final Pattern MARK = Pattern.compile("planted: ([a-z-]+(?:, [a-z-]+)*)");

    @Test
    void everyRuleFiresOnItsPlantedLinesAlone() throws URISyntaxException {
        Repo repo = Repo.at(planted());
        List<String> found = RepoChecks.check(repo).stream().map(Finding::where).toList();
        assertEquals(marked(repo), found);
    }

    @Test
    void everyRuleHasAPlantedMistake() throws URISyntaxException {
        Set<String> planted = marked(Repo.at(planted())).stream().map(where -> where.substring(where.lastIndexOf(' ')
            + 1)).collect(Collectors.toCollection(TreeSet::new));
        Set<String> rules = Stream.of(Rule.values()).map(Rule::id).collect(Collectors.toCollection(TreeSet::new));
        assertEquals(rules, planted);
    }

    /** Where the planted mistakes lie, as the tests' resources hold them. */
    private static Path planted() throws URISyntaxException {
        return Path.of(PlantedMistakesTest.class.getResource("/planted").toURI());
    }

    /** Each planted line's rules, as findings place them: {@code path:line: rule}, in their order. */
    private static List<String> marked(Repo repo) {
        List<Finding> marks = new ArrayList<>();
        for (String path : repo.files()) {
            List<String> lines = repo.lines(path);
            for (int line = 1; line <= lines.size(); line++) {
                marks.addAll(marks(path, line, lines.get(line - 1)));
            }
        }
        return marks.stream().sorted().map(Finding::where).toList();
    }

    private static List<Finding> marks(String path, int line, String text) {
        Matcher mark = MARK.matcher(text);
        if (!mark.find()) {
            return List.of();
        }
        return Stream.of(mark.group(1).split(", ")).map(PlantedMistakesTest::rule)
            .map(rule -> new Finding(path, line, rule, "")).toList();
    }

    private static Rule rule(String id) {
        return Stream.of(Rule.values()).filter(rule -> rule.id().equals(id)).findFirst()
            .orElseThrow(() -> new AssertionError("a mark names no rule: " + id));
    }
}
