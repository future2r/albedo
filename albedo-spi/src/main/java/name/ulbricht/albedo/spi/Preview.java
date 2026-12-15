package name.ulbricht.albedo.spi;

/// Shortens texts that are shown in a small place, such as the detail of a [Symbol] or a part of a message.
public final class Preview {

    private static final String CUT = "…";

    private Preview() {
    }

    /// Returns a text, or its start followed by `…` if it is too long. A character made of two `char` values, such as
    /// an emoji, is never cut in two.
    ///
    /// @param text the text
    /// @param most how many `char` values the result has at most, including the `…`; at least 1
    /// @return the text or its start
    /// @throws IllegalArgumentException if `most` is less than 1
    public static String of(final String text, final int most) {
        if (most < 1) {
            throw new IllegalArgumentException("Invalid length: " + most);
        }
        if (text.length() <= most) {
            return text;
        }
        final var end = most - CUT.length();
        final var splits = end > 0 && Character.isSurrogatePair(text.charAt(end - 1), text.charAt(end));
        return text.substring(0, splits ? end - 1 : end) + CUT;
    }
}
