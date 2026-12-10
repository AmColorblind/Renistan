package android.content;

/** Cevrimdisi derleme icin en kucuk SharedPreferences (yalniz Dil.load ve ColorGroups.confusedMask'in kullandigi). */
public interface SharedPreferences {
    int getInt(String key, int defValue);

    boolean getBoolean(String key, boolean defValue);

    long getLong(String key, long defValue);
}
