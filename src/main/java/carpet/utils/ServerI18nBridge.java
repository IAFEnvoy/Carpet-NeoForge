package carpet.utils;

import com.iafenvoy.server.i18n.ServerI18nReloader;

/**
 * Keeps the direct Server I18n class reference out of {@link Translations}, so a
 * client-only Carpet install can run without the server-side Server I18n mod.
 */
final class ServerI18nBridge
{
    private ServerI18nBridge()
    {
    }

    static String translate(String language, String key)
    {
        return ServerI18nReloader.translate(language, key);
    }
}
