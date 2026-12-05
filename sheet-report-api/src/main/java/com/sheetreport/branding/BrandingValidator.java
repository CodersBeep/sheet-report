package com.sheetreport.branding;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Base64;
import java.util.regex.Pattern;

/**
 * Branding values end up inside generated HTML, so they are checked strictly: a hex color, a plain font stack,
 * and a small PNG or JPEG embedded as a data URI. SVG is refused on purpose (it can carry scripts).
 */
public final class BrandingValidator {

    public static final int MAX_LOGO_CHARS = 400_000; // about 300 KB of image
    private static final Pattern HEX = Pattern.compile("#[0-9a-fA-F]{6}");
    private static final Pattern FONT = Pattern.compile("[A-Za-z0-9 ,'\\-]{1,80}");
    private static final String PNG = "data:image/png;base64,";
    private static final String JPEG = "data:image/jpeg;base64,";

    private BrandingValidator() { }

    public static boolean isValidColor(String v) { return v != null && HEX.matcher(v).matches(); }

    public static boolean isValidFont(String v) { return v != null && FONT.matcher(v).matches(); }

    public static boolean isValidLogo(String v) {
        if (v == null || v.length() > MAX_LOGO_CHARS) return false;
        boolean png = v.startsWith(PNG);
        if (!png && !v.startsWith(JPEG)) return false;
        try {
            byte[] bytes = Base64.getDecoder().decode(v.substring(png ? PNG.length() : JPEG.length()));
            if (bytes.length < 8) return false;
            return png
                    ? (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G'
                    : (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF;
        } catch (IllegalArgumentException notBase64) {
            return false;
        }
    }

    /** Rejects anything unsafe with a message the user can act on. Blank values mean "use the default". */
    public static void validate(BrandingConfig c) {
        if (c == null) return;
        if (notBlank(c.getPrimaryColor()) && !isValidColor(c.getPrimaryColor())) throw bad("Choose a color like #2A56E8.");
        if (notBlank(c.getFontFamily()) && !isValidFont(c.getFontFamily())) throw bad("That font name is not supported.");
        if (notBlank(c.getLogoUrl()) && !isValidLogo(c.getLogoUrl())) {
            throw bad("The logo must be a PNG or JPEG under 300 KB.");
        }
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }
    private static ResponseStatusException bad(String m) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, m); }
}
