package net.donila.friend.diary.book;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Собирает текст одной страницы дневника из черновика дня. */
final class DiaryBookPages {

    private static final int MAX_LINES = 4;   // событий за день
    private static final int MAX_PLANS = 2;   // планов на завтра

    // Ключи сверить с diary_ru_ru.json — имена должны совпадать дословно.
    private static final String K_HEADER = "mcfriend.diary.page.header";
    private static final String K_HEADER_EMPTY = "mcfriend.diary.page.header_empty";
    private static final String K_EMPTY_NOTE = "mcfriend.diary.page.empty_note";
    private static final String K_THOUGHT = "mcfriend.diary.thought";
    private static final String K_PLANS = "mcfriend.diary.plan.prefix";
    private static final String K_PLAN_BED = "mcfriend.diary.plan.bed";
    private static final String K_PLAN_FIGHT = "mcfriend.diary.plan.fight";
    private static final String K_PLAN_NO_LAVA = "mcfriend.diary.plan.no_lava";
    private static final String K_EV_DIAMOND = "mcfriend.diary.event.diamond";
    private static final String K_EV_REVIVED = "mcfriend.diary.event.revived";
    private static final String K_EV_GENERIC = "mcfriend.diary.event.generic";
    private static final String K_LAVA = "mcfriend.diary.lava.winning_lava";
    private static final String K_RAIN = "mcfriend.diary.weather.rain";
    private static final String K_THUNDER = "mcfriend.diary.weather.thunder";
    private static final String K_SIGN = "mcfriend.diary.page.sign";

    private DiaryBookPages() {
    }

    static String compose(DiaryBook.Draft d, DiaryBook.Hints hints) {
        boolean empty = d.events.isEmpty() && d.lava < 0 && !d.rain && !d.thunder;
        StringBuilder sb = new StringBuilder();
        sb.append(DiaryBookLang.tr(empty ? K_HEADER_EMPTY : K_HEADER)).append('\n');

        int lines = 0;
        for (Map.Entry<String, Integer> e : d.events.entrySet()) {
            if (lines >= MAX_LINES) break;
            String key;
            if (e.getKey().equals(DiaryBook.W_DIAMOND)) {
                key = K_EV_DIAMOND;                 // %1$s — сколько
            } else if (e.getKey().equals(DiaryBook.W_REVIVED)) {
                key = K_EV_REVIVED;
            } else {
                key = K_EV_GENERIC;                 // %1$s — что, %2$s — сколько (аргументы сверить с шаблоном)
            }
            sb.append(DiaryBookLang.tr(key, e.getKey(), String.valueOf(e.getValue()))).append('\n');
            lines++;
        }

        if (d.lava >= 0) {
            // %1$s — счёт «я», %2$s — счёт «лава»; пока ставим общий счёт в оба, сверить с шаблоном
            sb.append(DiaryBookLang.tr(K_LAVA, String.valueOf(d.lava), String.valueOf(d.lava))).append('\n');
        }
        if (d.thunder) {
            sb.append(DiaryBookLang.tr(K_THUNDER)).append('\n');
        } else if (d.rain) {
            sb.append(DiaryBookLang.tr(K_RAIN)).append('\n');
        }

        sb.append('\n');
        sb.append(DiaryBookLang.tr(K_THOUGHT)).append('\n');

        List<String> plans = new ArrayList<>();
        if (hints != null && hints.noBed()) plans.add(DiaryBookLang.tr(K_PLAN_BED));
        if (hints != null && hints.fightStagnant()) plans.add(DiaryBookLang.tr(K_PLAN_FIGHT));
        if (d.lava >= 0) plans.add(DiaryBookLang.tr(K_PLAN_NO_LAVA));
        if (!plans.isEmpty()) {
            sb.append('\n');
            sb.append(DiaryBookLang.tr(K_PLANS)).append('\n');
            for (int i = 0; i < Math.min(MAX_PLANS, plans.size()); i++) sb.append(plans.get(i)).append('\n');
        }

        sb.append('\n');
        sb.append(DiaryBookLang.tr(K_SIGN));
        return sb.toString();
    }
}
