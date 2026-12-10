package android.content;

/** Cevrimdisi derleme icin en kucuk SharedPreferences (Dil.load, ColorGroups.confusedMask, SymbolPainter.load). */
public interface SharedPreferences {
    int getInt(String key, int defValue);

    boolean getBoolean(String key, boolean defValue);

    long getLong(String key, long defValue);

    boolean contains(String key);

    String getString(String key, String defValue);
}
