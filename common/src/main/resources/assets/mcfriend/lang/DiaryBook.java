package net.donila.friend.diary.book;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.donila.friend.diary.Diary;
import net.donila.friend.diary.Trifles;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.WrittenText; // ПРОВЕРИТЬ пакет в 1.21.1: record WrittenText(String raw)
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.WritableBookContent;

/**
 * Личный дневник Бори в ванильной книге с пером (minecraft:writable_book).
 *
 * 1. Игрок даёт Боре книгу с пером (ПКМ по Боре) — мод помечает книгу меткой
 *    и ведёт счётчик боровских страниц прямо на этой книге (едет вместе с ней).
 * 2. Каждые тики мод читает НОВЫЕ записи журнала Diary (по монотонному id)
 *    и складывает их в черновик текущего дня. Оригинальный Diary не трогаем.
 * 3. На границе дня черновик превращается в страницу и дописывается в помеченную
 *    книгу из инвентаря игрока-хозяина.
 * 4. Книги нет или она заполнена — дни копятся в backlog Бори; принесёт новую —
 *    получит накопленное пачкой.
 * 5. Лимит — 12 боровских страниц на книгу. Свои записи игрока не считаются и не трогаются.
 *
 * Все ключи состояния — с префиксом mcfriendDiaryBook*, чтобы не пересекаться с NBT оригинала.
 */
public final class DiaryBook {

    public static final int PAGE_LIMIT = 12;
    public static final long DAY_TICKS = Diary.DAY_LENGTH;

    private static final String MARK = "mcfriendDiary";
    private static final String COUNT = "mcfriendDiaryPages";

    // Имена событий в Diary («что»). СТРОГО СВЕРИТЬ с реальными: grep «.write(» по common.
    public static final String W_DIAMOND = "алмаз";
    public static final String W_LAVA = "лава";
    public static final String W_REVIVED = "подняли";

    /** Где искать помеченную книгу (инвентарь игрока-хозяина; точка интеграции). */
    public interface BookFinder {
        ItemStack find();
    }

    /** Мостики к внешнему состоянию Бори. Заполняются в месте интеграции. */
    public interface Hints {
        boolean noBed();          // у Бори нет кровати
        boolean fightStagnant();  // уровень драки не рос весь день
        void say(String langKey); // реплика над головой, как mcfriend.sleep.borya_no_bed
    }

    /** Черновик одного прошедшего дня. */
    public static final class Draft {
        public final long day;
        public final Map<String, Integer> events = new LinkedHashMap<>();
        public int lava = -1; // -1 = лавы не было; иначе — счёт «лава побеждала»
        public boolean rain, thunder;

        Draft(long day) { this.day = day; }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putLong("день", day);
            CompoundTag ev = new CompoundTag();
            for (Map.Entry<String, Integer> e : events.entrySet()) ev.putInt(e.getKey(), e.getValue());
            t.put("события", ev);
            t.putInt("лава", lava);
            t.putBoolean("дождь", rain);
            t.putBoolean("гроза", thunder);
            return t;
        }

        static Draft load(CompoundTag t) {
            Draft d = new Draft(t.getLong("день"));
            CompoundTag ev = t.getCompound("события");
            for (String key : ev.getAllKeys()) d.events.put(key, ev.getInt(key));
            d.lava = t.getInt("лава");
            d.rain = t.getBoolean("дождь");
            d.thunder = t.getBoolean("гроза");
            return d;
        }
    }

    /** Состояние модуля. Живёт в NBT Бори рядом с Diary.save/load. */
    public static final class State {
        public long seenId;
        public long curDay = Long.MIN_VALUE;
        public int lavaTotal;
        public boolean lavaToday, rainToday, thunderToday;
        public final Map<String, Integer> dayEvents = new LinkedHashMap<>();
        public final List<Draft> backlog = new ArrayList<>();

        Draft toDraft(long day) {
            Draft d = new Draft(day);
            d.events.putAll(dayEvents);
            if (lavaToday) d.lava = lavaTotal;
            d.rain = rainToday;
            d.thunder = thunderToday;
            return d;
        }

        void newDay(long day) {
            curDay = day;
            dayEvents.clear();
            lavaToday = false;
            rainToday = false;
            thunderToday = false;
        }

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putLong("seen", seenId);
            t.putLong("curDay", curDay);
            t.putInt("lavaTotal", lavaTotal);
            t.putBoolean("lavaToday", lavaToday);
            t.putBoolean("rainToday", rainToday);
            t.putBoolean("thunderToday", thunderToday);
            CompoundTag ev = new CompoundTag();
            for (Map.Entry<String, Integer> e : dayEvents.entrySet()) ev.putInt(e.getKey(), e.getValue());
            t.put("события дня", ev);
            ListTag bl = new ListTag();
            for (Draft d : backlog) bl.add(d.save());
            t.put("накоплено", bl);
            return t;
        }

        public static State load(CompoundTag t) {
            State st = new State();
            st.seenId = t.getLong("seen");
            st.curDay = t.getLong("curDay");
            st.lavaTotal = t.getInt("lavaTotal");
            st.lavaToday = t.getBoolean("lavaToday");
            st.rainToday = t.getBoolean("rainToday");
            st.thunderToday = t.getBoolean("thunderToday");
            CompoundTag ev = t.getCompound("события дня");
            for (String key : ev.getAllKeys()) st.dayEvents.put(key, ev.getInt(key));
            ListTag bl = t.getList("накоплено", 10);
            for (int i = 0; i < bl.size(); i++) st.backlog.add(Draft.load(bl.getCompound(i)));
            return st;
        }
    }

    /** Вызывать каждый тик там, где у Бори уже есть доступ к Diary и ServerLevel. */
    public static void tick(ServerLevel level, Diary diary, State st, BookFinder finder, Hints hints) {
        long now = level.getDayTime();
        long day = Math.floorDiv(now, DAY_TICKS);
        if (level.isRaining()) st.rainToday = true;
        if (level.isThundering()) st.thunderToday = true;

        // все() отдаёт записи от новых к старым; Diary сам чистит просроченные — не мешаем
        for (Diary.Entry e : diary.all(now)) {
            if (e.id() <= st.seenId) break;
            st.seenId = e.id();
            String what = e.what();
            if (Trifles.EVENT.equals(what)) continue; // «мелочи» — это уже готовый пересказ, не считаем
            if (W_LAVA.equals(what)) {
                st.lavaToday = true;
                st.lavaTotal += Math.max(1, e.count());
            }
            st.dayEvents.merge(what, Math.max(1, e.count()), Integer::sum);
        }

        if (st.curDay == Long.MIN_VALUE) {
            st.curDay = day;
            return;
        }
        if (day != st.curDay) {
            Draft d = st.toDraft(st.curDay);
            st.newDay(day);
            st.backlog.add(d);
            flush(st, finder, hints);
        }
    }

    /** Игрок дал Боре книгу с пером. Вызывать из обработчика ПКМ по Боре. */
    public static void giveBook(ItemStack book, State st, Hints hints) {
        stamp(book);
        if (pages(book) >= PAGE_LIMIT) {
            hints.say("mcfriend.diary.book_full"); // «книга кончилась. принеси новую.»
            return;
        }
        hints.say("mcfriend.diary.book_take"); // «не подглядывай.»
        while (!st.backlog.isEmpty() && pages(book) < PAGE_LIMIT) {
            if (!writeToBook(book, DiaryBookPages.compose(st.backlog.get(0), hints))) break;
            bump(book);
            st.backlog.remove(0);
        }
    }

    private static void flush(State st, BookFinder finder, Hints hints) {
        while (!st.backlog.isEmpty()) {
            ItemStack book = finder.find();
            if (book == null) return;      // книги нет — копим дальше
            if (pages(book) >= PAGE_LIMIT) return; // полная — ждём новую
            if (!writeToBook(book, DiaryBookPages.compose(st.backlog.get(0), hints))) return;
            bump(book);
            st.backlog.remove(0);
        }
    }

    // ---- книга с пером: только чтение/дописывание, чужой текст не трогаем ----

    public static boolean writeToBook(ItemStack book, String page) {
        WritableBookContent content = book.get(DataComponents.WRITABLE_BOOK_CONTENT);
        if (content == null) return false;
        List<WrittenText> pages = new ArrayList<>();
        content.pages().forEach(pages::add);
        if (pages.size() >= 100) return false; // ванильный предел книги
        pages.add(new WrittenText(shorten(page)));
        book.set(DataComponents.WRITABLE_BOOK_CONTENT, new WritableBookContent(pages));
        return true;
    }

    private static String shorten(String page) {
        return page.length() <= 1000 ? page : page.substring(0, 980) + "\n\nдальше лень. коротко: день был.";
    }

    public static void stamp(ItemStack book) {
        CompoundTag tag = data(book).copyTag();
        boolean changed = false;
        if (!tag.contains(MARK)) { tag.putInt(MARK, 1); changed = true; }
        if (!tag.contains(COUNT)) { tag.putInt(COUNT, 0); changed = true; }
        if (changed) book.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    public static int pages(ItemStack book) {
        return data(book).copyTag().getInt(COUNT);
    }

    private static boolean hasMark(ItemStack book) {
        return data(book).copyTag().contains(MARK);
    }

    private static void bump(ItemStack book) {
        CompoundTag tag = data(book).copyTag();
        tag.putInt(COUNT, tag.getInt(COUNT) + 1);
        book.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    private static CustomData data(ItemStack book) {
        return book.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
    }

    private DiaryBook() {
    }
}
