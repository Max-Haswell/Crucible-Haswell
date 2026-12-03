package io.github.haswellcore.util;

/**
 * Used in place we need a custom toString, but changing the original class toString can break things
 */
public interface IHaswellCoreString {
    String haswell_toString();
}
