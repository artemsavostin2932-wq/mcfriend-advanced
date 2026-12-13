package net.donila.friend.diary.book;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Читает тексты страниц из lang-файлов мода на сервере.
 * Ваниль на выделенном сервере переводов не держит, поэтому грузим
 * assets/mcfriend/lang/<код>.json сами и подставляем в шаблоны страниц.
 *
 * ВАЖНО: страница в книге — статический текст, язык застывает в момент записи.
 * Какую строку кода языка брать — решить с мейнтейнером (в issue #19 дневник
 * переводится по языку читающего; для книги так не получится, нужен язык конфига).
 */
public final class DiaryBookLang {

    /** Отдаёт InputStream на ресурс мода. Подключается по лоадеру (Fabric/NeoForge/Forge). */
    public interface Opener {
        InputStream open(String path) throws Exception;
    }

    private static volatile Opener opener;
    private static volatile String code = "ru_ru";
    private static volatile Map<String, String> map;

    public static void setup(Opener resourceOpener, String langCode) {
        opener = resourceOpener;
        code = langCode;
        map = null;
        ensure();
    }

    private static void ensure() {
        Map<String, String> m = map;
        if (m != null) return;
        Map<String, String> loaded = new HashMap<>();
        try (InputStream in = opener.open("assets/mcfriend/lang/" + code + ".json")) {
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (String key : root.keySet()) loaded.put(key, root.get(key).getAsString());
        } catch (Exception e) {
            // файла нет — страницы напишутся ключами; заметно сразу на тесте
        }
        map = loaded;
    }

    public static String tr(String key, String... args) {
        ensure();
        String s = map.get(key);
        if (s == null) return key;
        for (int i = 0; i < args.length; i++) {
            s = s.replace("%" + (i + 1) + "$s", args[i]);
        }
        return s;
    }

    private DiaryBookLang() {
    }
}
