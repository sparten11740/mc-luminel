package dev.luminel.render;

import java.util.List;

/** Planted: the code style's mistakes, each line marked with the rule it breaks, beside what the rules allow. */
final class Style {
    /** A line past 120 columns, and one at 120, which is allowed. */
    static final String WIDE = "......................................................................"; // planted: line-width
    static final String AT_THE_EDGE = "...............................................................................";
	static final int TABBED = 1; // planted: indent
     static final int OFF_THE_LEVELS = 2; // planted: indent
    /** A text block's lines and a comment's keep any indent. */
    static final String BLOCK = """
       three spaces in
      """;
    /*
       three spaces in a comment
     */

    static final class Undocumented { // planted: class-javadoc
    }

    /** Documented, as a record may be. */
    record Documented(int value) {
    }

    void nested(int[] values) {
        for (int value : values) {
            if (value > 0) {
                while (value > 1) { // planted: nesting
                    value--;
                }
            } else if (value < 0) {
                value++;
            }
        }
    }

    /** An else-if stands level with its if: two deep at most here. */
    void chained(int value) {
        if (value > 0) {
            if (value > 1) {
                value--;
            } else if (value > 2) {
                value -= 2;
            } else if (value > 3) {
                value -= 3;
            } else {
                value = 0;
            }
        }
    }

    /** A loop in an else at the second level is the third. */
    void inElse(int value) {
        if (value > 0) {
            if (value > 1) {
                value--;
            } else {
                for (int at = 0; at < value; at++) { // planted: nesting
                    value--;
                }
            }
        }
    }

    /** A method of an anonymous class counts its nesting afresh. */
    Runnable anonymous(int value) {
        if (value > 0) {
            return new Runnable() {
                @Override
                public void run() {
                    if (value > 1) {
                        if (value > 2) {
                            System.out.println(value);
                        }
                    }
                }
            };
        }
        return null;
    }

    void lambdas(List<Integer> values) {
        values.forEach(value -> { // planted: lambda-in-call
            int twice = value * 2;
            System.out.println(twice);
        });
        values.forEach(value -> {
            System.out.println(value);
        });
        values.forEach(value -> System.out.println(value));
        Runnable named = () -> {
            int one = 1;
            System.out.println(one);
        };
        new Thread((Runnable) () -> { // planted: lambda-in-call
            int one = 1;
            System.out.println(one);
        }).start();
        named.run();
    }
}
