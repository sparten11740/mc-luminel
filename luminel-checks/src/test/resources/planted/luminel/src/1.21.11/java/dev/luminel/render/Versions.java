package dev.luminel.render;

/** Planted: Stonecutter's conditions in the tree for 1.21.11 to 26.3. */
final class Versions {
    //? if >=26.1 {
    /*static final int LATER = 1;
    *///?} else
    static final int LATER = 0;
    //? if >=26.1 && <26.3 {
    /*static final int BETWEEN = 1;
    *///?} else {
    static final int BETWEEN = 0;
    //?}
    /* planted: stonecutter-range */ //? if >=1.21.11 {
    static final int ALWAYS = 1;
    //?}
    /* planted: stonecutter-range */ //? if <1.21.11
    static final int NEVER = 0;
    /* planted: stonecutter-range */ //? if >26.3
    static final int PAST = 0;
    // Mentioned in a comment, `//? if >=1.21.11 {` is no condition; nor in a string:
    static final String MENTIONED = "//? if >=1.21.11 {";
    /* planted: stonecutter-blocks */ //?}
    /* planted: stonecutter-blocks */ //? if <26.3 {
    static final int OPEN = 0;
}
