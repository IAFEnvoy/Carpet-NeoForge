package carpet.utils;

import carpet.CarpetExtension;
import carpet.CarpetServer;
import carpet.CarpetSettings;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Translation access for Carpet.
 *
 * <p>The actual language data is provided by <b>Server I18n API</b>, which loads
 * {@code data/<namespace>/lang/<language>.json} from the server's data packs and
 * picks the language of the player a message is sent to. Carpet therefore no longer
 * keeps its own language map: {@link #tr(CommandSourceStack, String, Object...)} asks
 * Server I18n for the correct translation, and only falls back to Carpet's classpath
 * resources for very early calls (such as the rule dump) where the server has not
 * loaded its data packs yet.</p>
 */
public class Translations
{
    /**
     * Per-language translations contributed by {@link CarpetExtension}s.
     * Server I18n only reads resource packs, so extension-provided maps are overlaid
     * on top of its data here.
     */
    private static final Map<String, Map<String, String>> EXTENSION_TRANSLATIONS = new ConcurrentHashMap<>();

    private static final String DEFAULT_LANGUAGE = "en_us";

    private static volatile Map<String, String> DEFAULT_TRANSLATIONS;

    /**
     * Translates a key using Carpet's configured fallback language.
     */
    public static String tr(String key)
    {
        return tr((CommandSourceStack) null, key);
    }

    /**
     * Translates a key, returning {@code str} when the key is not present.
     * This overload is the historical "default value" overload, not a format-argument overload.
     */
    public static String tr(String key, String str)
    {
        String translated = tr((CommandSourceStack) null, key);
        return translated.equals(key) ? str : translated;
    }

    /**
     * Translates a key for the language of {@code source} (or Carpet's configured
     * language when the source is not a player) and applies the supplied format arguments.
     */
    public static String tr(CommandSourceStack source, String key, Object... args)
    {
        String language = languageFor(source);
        String translation = extensionTranslations(language).get(key);
        if (translation == null)
        {
            translation = extensionTranslations(DEFAULT_LANGUAGE).get(key);
        }
        if (translation == null)
        {
            translation = serverI18nTranslate(language, key);
            if (translation.equals(key))
            {
                // Server I18n has no data before the server loads its packs (e.g. rule dumps).
                String defaultTranslation = getDefaultTranslation(key);
                if (defaultTranslation != null)
                {
                    translation = defaultTranslation;
                }
                else
                {
                    String fallback = FALLBACKS.get(key);
                    if (fallback != null)
                    {
                        translation = fallback;
                    }
                }
            }
        }
        return args.length == 0 ? translation : String.format(translation, args);
    }

    public static String trOrNull(String key)
    {
        String translated = tr(key);
        return translated.equals(key) ? null : translated;
    }

    public static boolean hasTranslations()
    {
        return getDefaultTranslation(TranslationKeys.VERSION) != null;
    }

    public static boolean hasTranslation(String key)
    {
        return !tr(key).equals(key);
    }

    public static Map<String, String> getTranslationFromResourcePath(String path)
    {
        InputStream langFile = Translations.class.getClassLoader().getResourceAsStream(path);
        if (langFile == null) {
            // we don't have that language
            return Collections.emptyMap();
        }
        Gson gson = new GsonBuilder().setLenient().create();
        return gson.fromJson(new InputStreamReader(langFile, StandardCharsets.UTF_8),
                new TypeToken<Map<String, String>>() {});
    }

    /**
     * Clears the cache of extension-provided translations, so extensions can reload
     * their language data on {@code /reload}.
     */
    public static void updateLanguage()
    {
        EXTENSION_TRANSLATIONS.clear();
    }

    public static boolean isValidLanguage(String newValue)
    {
        // will put some validations for availble languages at some point
        return true;
    }

    private static String languageFor(CommandSourceStack source)
    {
        if (source != null && source.isPlayer())
        {
            ServerPlayer player = source.getPlayer();
            if (player != null)
            {
                String language = player.clientInformation().language();
                if (language != null && !language.isEmpty())
                {
                    return language;
                }
            }
        }
        return CarpetSettings.language;
    }

    private static Map<String, String> extensionTranslations(String language)
    {
        return EXTENSION_TRANSLATIONS.computeIfAbsent(language, Translations::loadExtensionTranslations);
    }

    private static Map<String, String> loadExtensionTranslations(String language)
    {
        Map<String, String> translations = new HashMap<>();
        for (CarpetExtension ext : CarpetServer.extensions)
        {
            Map<String, String> extMappings = ext.canHasTranslations(language);
            if (extMappings == null) continue; // would be nice to get rid of this, but too many extensions return null where they don't know they do
            boolean warned = false;
            for (var entry : extMappings.entrySet()) {
                var key = entry.getKey();
                // Migrate the old format
                if (!key.startsWith("carpet.")) {
                    if (key.startsWith("rule.")) {
                        // default to carpet's settings manager. Custom managers are really uncommon and the known ones don't provide translations anyway
                        key = TranslationKeys.BASE_RULE_NAMESPACE.formatted("carpet") + key.substring(5);
                    } else if (key.startsWith("category.")) {
                        key = TranslationKeys.CATEGORY_PATTERN.formatted("carpet", key.substring(9));
                    }
                    if (!warned && key != entry.getKey()) {
                        CarpetSettings.LOG.warn("""
                                Found outdated translation keys in extension '%s'!
                                These won't be supported in a later Carpet version!
                                Carpet will now try to map them to the correct keys in a best-effort basis""".formatted(ext.getClass().getName()));
                        warned = true;
                    }
                }
                translations.putIfAbsent(key, entry.getValue());
            }
        }
        return translations;
    }

    private static String serverI18nTranslate(String language, String key)
    {
        try
        {
            return ServerI18nBridge.translate(language, key);
        }
        catch (LinkageError ignored)
        {
            // Server I18n is a server-side dependency; a client-only Carpet install
            // falls back to the bundled en_us resources below.
            return key;
        }
    }

    private static String getDefaultTranslation(String key)
    {
        Map<String, String> translations = DEFAULT_TRANSLATIONS;
        if (translations == null)
        {
            translations = getTranslationFromResourcePath("data/carpet/lang/en_us.json");
            DEFAULT_TRANSLATIONS = translations;
        }
        return translations.get(key);
    }

    // fallbacks for old rules that don't define rule descriptions or stuff in language files yet
    // to be removed when old settings system is removed and translation refactor is finished

    private static final Map<String, String> FALLBACKS = new HashMap<>();
    /**
     * @deprecated if you compile against this method I'll steal your kneecaps
     */
    @Deprecated(forRemoval = true)
    public static void registerFallbackTranslation(String key, String description) {
        FALLBACKS.put(key, description);
    }
}
