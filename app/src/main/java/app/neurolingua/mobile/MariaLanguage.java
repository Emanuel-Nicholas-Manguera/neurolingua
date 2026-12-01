package app.neurolingua.mobile;

import android.content.Context;
import java.util.Locale;
import java.util.regex.Pattern;

enum MariaLanguage {
    AUTO("Automatic", "auto"), EN("English", "en"), FIL("Filipino", "tl"), MIX("Taglish", "tl");
    final String label, whisper;
    MariaLanguage(String label, String whisper) { this.label = label; this.whisper = whisper; }
    static MariaLanguage selected(Context context) {
        String name = context.getSharedPreferences("maria_voice", 0).getString("language", "AUTO");
        try { return valueOf(name); } catch (IllegalArgumentException ignored) { return AUTO; }
    }
    void select(Context context) {
        context.getSharedPreferences("maria_voice", 0).edit().putString("language", name()).apply();
    }
    private static final Pattern TAGALOG = Pattern.compile("\\b(ako|ko|po|ang|ng|mga|paano|saan|ano|ilan|akin|aking|kong|yung|iyong|mali|resulta|simulan|pwede|puwede|pakita|nakaraan|tama|makikita|magkano|pagsusuri|nakuh[a-z]*)\\b");
    private static final Pattern ENGLISH = Pattern.compile("\\b(score|check|start|test|results?|settings|assessment|voice|help|last|please|review|wrong|history|change)\\b");
    MariaLanguage replyLanguage(String message) {
        if (this != AUTO) return this;
        String lower = message.toLowerCase(Locale.ROOT);
        if (!TAGALOG.matcher(lower).find()) return EN;
        return ENGLISH.matcher(lower).find() ? MIX : FIL;
    }
    String pick(String english, String filipino, String taglish) {
        if (this == FIL) return filipino;
        if (this == MIX) return taglish;
        return english;
    }
}
