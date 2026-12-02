package io.github.haswell.util;

/**
 * Used in place we need a custom toString, but changing the original class toString can break things
 */
public interface IHaswellString {
    String haswell_toString();
}
