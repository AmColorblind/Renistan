package android.content;

/** Cevrimdisi derleme icin en kucuk SharedPreferences (yalniz Dil.load'un kullandigi). */
public interface SharedPreferences {
    int getInt(String key, int defValue);
}
