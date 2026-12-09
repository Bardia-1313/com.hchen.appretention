package com.hchen.appretention.data.prop;

/**
 * Canonical string constants used to set boolean / numeric system
 * properties via {@code SystemPropTool.setProp}.
 *
 * <p>Centralising these literals prevents subtle drift — e.g. the value
 * {@code "true"} being accidentally typed as {@code "True"} and silently
 * failing the {@link Boolean#parseBoolean} check on the read side.</p>
 */
public final class SystemProp {
    private SystemProp() {
    }

    public static final String TRUE = "true";
    public static final String FALSE = "false";
    public static final String ZERO = "0";
    public static final String ONE = "1";
}
