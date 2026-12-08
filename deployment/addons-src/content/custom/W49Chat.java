package content.custom;

import core.api.StartupListener;
import core.game.node.entity.player.Player;
import core.game.system.task.Pulse;
import core.game.world.GameWorld;
import core.game.world.repository.Repository;
import core.net.packet.OutgoingPacket;
import core.net.packet.PacketRepository;
import core.net.packet.context.MessageContext;
import core.net.packet.out.CommunicationMessage;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * w49-realism-chat (the test notes): five chat-realism switches from the 11-26 realism cross-check, each
 * default off and read once here. With all five off this class does nothing: startup returns before any log line or
 * pulse, and every hook in BotChat / Scenes / Deals is one whole line behind its constant.
 *   -Dbots.chat.humanTiming  R-06b/c: the Scenes greet waits 2-4 s like typing; quest / level gz carry no hidden numbers
 *   -Dbots.chat.inWorld      R-05b: in-world wording for the "bot" shark, the "website" shrug and the "real adventurers" count
 *   -Dbots.deals.quietCallout R-13b: no bank callout without an audience; the haul goes to the Exchange at once (same coin path)
 *   -Dbots.clanChat          R-02b: a clan bot answers a real player's clan line; sparse bot chatter while a human listens
 *   -Dbots.emoteReact        R-12a: an idle bot within 5 tiles answers a real player's social emote
 * Every firing logs a "[W49] <tag>" line; "[W49] hour: ..." totals them once a world hour.
 */
public final class W49Chat implements StartupListener {
    static final boolean TIMING = Boolean.getBoolean("bots.chat.humanTiming");
    static final boolean IN_WORLD = Boolean.getBoolean("bots.chat.inWorld");
    static final boolean QUIET = Boolean.getBoolean("bots.deals.quietCallout");
    static final boolean CLAN = Boolean.getBoolean("bots.clanChat");
    static final boolean EMOTE = Boolean.getBoolean("bots.emoteReact");
    static final boolean ANY = TIMING || IN_WORLD || QUIET || CLAN || EMOTE;
    static final Random RNG = new Random(); // W49's own draws: never BotChat's, Scenes' or Deals' (their draw order is untouched)
    static final String[] TAGS = {"greetDelay", "questGz", "levelGz", "inWorld", "quietCallout skipped", "quietCallout kept", "clan reply", "clan banter", "emoteReact"};
    static final Map<String, AtomicInteger> HOUR = new ConcurrentHashMap<>();

    static void count(String tag) { HOUR.computeIfAbsent(tag, k -> new AtomicInteger()).incrementAndGet(); }
    static void fire(String tag, String detail) { count(tag); System.out.println("[W49] " + tag + (detail == null || detail.isEmpty() ? "" : " " + detail)); }
    /** The hourly line; resets the counters. */
    static String hourLine() {
        StringBuilder b = new StringBuilder("hour:");
        for (String t : TAGS) { AtomicInteger n = HOUR.get(t); b.append(' ').append(t.replace(' ', '_')).append('=').append(n == null ? 0 : n.getAndSet(0)); }
        return b.toString();
    }
    static String pick(Random r, String... a) { return a[r.nextInt(a.length)]; }

    // ------------------------------------------------------------ 1. humanTiming (R-06b/c)

    /** Pure: ticks before a Scenes greeting goes out, 2.0-4.0 s typed, at least 4 ticks: 4-6 ticks (2.4-3.6 s). */
    static int greetTicks(Random r) { int ms = 2000 + r.nextInt(2001); return Math.max(4, ms / 600); }

    /** Scenes.Greet.greet with the flag on: the same two lines in the same draw order, typed instead of instant. */
    static void sceneGreet(Player bot, Player p, boolean local) {
        final String hello = Scenes.pick(Scenes.GREET_LINES);
        final String point = Scenes.Greet.pointLine(p.getLocation());
        final int t = greetTicks(RNG);
        fire("greetDelay", "bot=" + bot.getUsername() + " ms=" + t * 600);
        GameWorld.getPulser().submit(new Pulse(t) {
            int step;
            @Override public boolean pulse() {
                try {
                    if (!bot.isActive() || !Scenes.on(Scenes.GREET)) { if (local) bot.face(null); return true; }
                    if (step++ == 0) { Scenes.say(Scenes.GREET, bot, hello); setDelay(3); return false; }
                    Scenes.say(Scenes.GREET, bot, point);
                    if (local) bot.face(null);
                } catch (Throwable ignored) { }
                return true;
            }
        });
    }

    static final String[] QUEST_GZ = {"gz on the quest", "Gz %s!", "Quest done? Gz!", "Nice one, gz", "grats on the quest %s", "gz! what's next?", "woo, gz"};
    static final String[] LEVEL_GZ = {"gz", "gz %s", "nice lvl", "grats", "gz!", "nice one", "gratz %s", "woo, gz", "grats on the level"};
    /** Pure: a quest gz with no quest-point number (QP is not on the 2009 hiscores). */
    static String questLine(String name, Random r) { return String.format(pick(r, QUEST_GZ), name); }
    /** Pure: a level gz from the fireworks alone, no level number or skill. */
    static String levelLine(String name, Random r) { return String.format(pick(r, LEVEL_GZ), name); }

    // ------------------------------------------------------------ 2. inWorld (R-05b)

    /** Each row: the meta phrase, then its pool of in-world wordings (w70: a pool, so nine replies are not one sentence nine times). */
    static final String[][] SWAPS = {
        {"A shark once bit a bot. The bot didn't notice.",
            "A shark once bit a guard on the Catherby pier. The guard didn't notice.",
            "A shark once bit a fisherman off Catherby. He didn't notice.",
            "A shark once bit a White Knight. The knight didn't notice.",
            "A shark once bit a dwarf at the Fishing Guild. The dwarf didn't notice.",
            "A shark once bit Hans. Hans kept walking."},
        {"Try the website, it knows everything.",
            "Ask the Lumbridge Sage, he knows everything.",
            "Reldo in the Varrock library might know.",
            "Try the Lumbridge Guide, he likes questions.",
            "Someone at the Grand Exchange will know.",
            "Ask Hans up at the castle, he's seen it all.",
            "The tutors in Lumbridge would know better than me."},
    };
    /** w70: the pool index each speaker last used per row (key -> one slot per row, -1 = none yet), and the fleet's last per row. */
    static final Map<Object, int[]> LAST_ALT = new java.util.concurrent.ConcurrentHashMap<>();
    static final int[] LAST_ANY = lastInit();
    static int[] lastInit() { int[] a = new int[SWAPS.length]; java.util.Arrays.fill(a, -1); return a; }
    /** Pure: a pool index in [0, n) that is neither this speaker's last nor the last anyone said (while the pool allows it). */
    static int nextAlt(int n, int lastOwn, int lastAny, Random r) {
        int free = 0;
        for (int i = 0; i < n; i++) if (i != lastOwn && i != lastAny) free++;
        if (free == 0) { lastAny = -1; for (int i = 0; i < n; i++) if (i != lastOwn) free++; }
        if (free == 0) return 0;
        int k = r.nextInt(free);
        for (int i = 0; i < n; i++) if (i != lastOwn && i != lastAny && k-- == 0) return i;
        return 0;
    }
    /** The in-world wording of a known meta line (flag on); anything else, or flag off, comes back as the same object. */
    static String inWorld(String line, boolean on) { return inWorld(line, on, null); }
    /** As above for one speaker (who = the bot's Persona): never the wording that speaker used last time, nor the one last heard from anyone. */
    static String inWorld(String line, boolean on, Object who) {
        if (!on || line == null) return line;
        for (int row = 0; row < SWAPS.length; row++) {
            String[] s = SWAPS[row];
            if (!line.contains(s[0])) continue;
            int[] own = who == null ? null : LAST_ALT.computeIfAbsent(who, k -> lastInit());
            int k = nextAlt(s.length - 1, own == null ? -1 : own[row], LAST_ANY[row], RNG);
            if (own != null) own[row] = k;
            LAST_ANY[row] = k;
            if (on == IN_WORLD) fire("inWorld", "'" + s[1 + k] + "'"); // the phrase said, not the meta key
            return line.replace(s[0], s[1 + k]);
        }
        return line;
    }
    /** Pure: the "who's online" answer for 2+ players without "real adventurers"; no draw (picked by the count). */
    static String online(int humans, String name) {
        String[] a = {"Fair few folk about today, " + name + ".", "Busy enough. The banks are heaving.", "Plenty about. More than yesterday."};
        return a[Math.abs(humans) % a.length];
    }

    // ------------------------------------------------------------ 3. quietCallout (R-13b)

    static final int HUMAN_RANGE = 20, BUYER_RANGE = 25, ARTISAN_RANGE = 35, GE_RANGE = 20, GE_X = 3165, GE_Y = 3487;
    /** Pure: is anyone there to hear a callout? A real player within 20, an eligible bot buyer within its range, or the GE. */
    static boolean audience(double humanD, double buyerD, double geD) { return humanD <= HUMAN_RANGE || buyerD <= BUYER_RANGE || geD <= GE_RANGE; }
    /** Pure: the route of a haul at arrive. "callout" (as before) or "supply" (straight to the Exchange). */
    static String route(boolean quiet, boolean audience) { return quiet && !audience ? "supply" : "callout"; }

    /**
     * Deals.arrive, flag on, after every existing no-callout check: true = call out as before; false = no audience, so
     * arrive returns false and AfkTasks supplies the haul to the Exchange through Ledger.supply at once, the same call an
     * unanswered callout makes at expiry (Deals.expire), so nobody else is paid and the coins are the same.
     * An eligible artisan within its 35-tile workshop range (as findBuyer) counts as within 25.
     */
    static boolean calloutHeard(Player seller, int id, int n) {
        double hd = Double.MAX_VALUE, bd = Double.MAX_VALUE;
        long unit = Math.max(1, Deals.ref(id) * Deals.DISCOUNT_PERCENT / 100);
        core.game.world.map.Location at = seller.getLocation();
        for (Player b : Repository.getPlayers()) {
            if (b == null || b == seller || !b.isActive() || b.getLocation().getZ() != at.getZ()) continue;
            double d = b.getLocation().getDistance(at);
            if (Companions.human(b)) { hd = Math.min(hd, d); continue; }
            if (!b.isArtificial() || d > (Artisans.ARTISAN_BOTS.contains(b) ? ARTISAN_RANGE : BUYER_RANGE)) continue;
            if (AfkTasks.RUNNING.containsKey(b.getUsername().toLowerCase(Locale.ROOT)) || QuestRunner.active(b)) continue;
            int want = Deals.wants(b, id, n);
            if (want > 0 && Ledger.Wallet.coins(b) >= unit * want) bd = Math.min(bd, Math.min(d, BUYER_RANGE)); // an artisan in its 35-tile workshop range counts as heard
        }
        double gd = at.getZ() != 0 ? Double.MAX_VALUE : Math.hypot(at.getX() - GE_X, at.getY() - GE_Y);
        boolean heard = audience(hd, bd, gd);
        if (heard) count("quietCallout kept");
        else fire("quietCallout skipped", seller.getUsername() + " " + n + " x " + Deals.name(id) + " -> Exchange");
        return heard;
    }

    // ------------------------------------------------------------ 4. clanChat (R-02b)

    static final ConcurrentLinkedQueue<String[]> HEARD = new ConcurrentLinkedQueue<>(); // {player name, message}
    static volatile long replyAt, banterAt;
    static volatile boolean tapped;
    static final String[][] BANTER = {
        {"anyone got a spare pick?", "check the GE, loads of iron ones"},
        {"slow day", "always is mid-week"},
        {"draynor trees are packed again", "try the willows south of the bank"},
        {"who's doing barcrawl later", "done it, never again lol"},
        {"cooked 200 lobs and burnt 40", "gauntlets help"},
        {"brb food", null},
        {"lumby goblins are back", "they never left"},
        {"anyone selling feathers", "fishing shop in port sarim"},
        {"just saw a guy in full rune at the chickens", "showing off probably"},
        {"varrock east bank is rammed", null},
    };

    /** Pure: a clan line worth answering: a question, a hello to the room, or one about the bots / clan. */
    static boolean addressed(String msg) {
        if (msg == null) return false;
        String t = msg.toLowerCase(Locale.ROOT).trim();
        if (t.isEmpty()) return false;
        if (t.indexOf('?') >= 0) return true;
        return t.matches("^(hi|hey|hello|yo|sup|hiya|morning|evening|anyone|any1|wb|gl|ty|thanks)\\b.*");
    }
    /** Pure: ticks before a clan reply: 5-10 s noticing it, then 40 ms a character typed (60 at most). */
    static int clanReplyTicks(Random r, int chars) { int ms = 5000 + r.nextInt(5001) + 40 * Math.min(Math.max(0, chars), 60); return (ms + 599) / 600; }
    /** Pure: the gap to the next bot-to-bot clan line, 15-25 min. */
    static long banterGapMs(Random r) { return (15 + r.nextInt(11)) * 60_000L; }

    /** Taps the clan message packet (an addon-side wrapper on the engine's outgoing packet map, like BotChat.hookChat). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void tapClan() {
        final OutgoingPacket inner = PacketRepository.OUTGOING_PACKETS.get(CommunicationMessage.class);
        if (inner == null) { System.out.println("[W49] clan tap: no CommunicationMessage packet"); return; }
        PacketRepository.OUTGOING_PACKETS.put(CommunicationMessage.class, new OutgoingPacket<MessageContext>() {
            @Override public void send(MessageContext ctx) {
                try { heard(ctx); } catch (Throwable ignored) { }
                inner.send(ctx);
            }
        });
        tapped = true;
        System.out.println("[W49] clan tap on");
    }
    /** A clan line reaches each human member, the sender too; the sender's own copy is the one counted (bots get no packets). */
    static void heard(MessageContext ctx) {
        if (ctx == null || ctx.getOpcode() != MessageContext.CLAN_MESSAGE || ctx.getPlayer() == null || ctx.getOther() == null) return;
        if (!ctx.getPlayer().getName().equalsIgnoreCase(ctx.getOther()) || ctx.getPlayer().isArtificial()) return;
        if (HEARD.size() < 20) HEARD.add(new String[]{ctx.getOther(), ctx.getMessage()});
    }

    static void clanTick(long now) {
        boolean humanIn = false;
        for (Player h : Repository.getPlayers()) if (h != null && h.isActive() && !h.isArtificial() && Companions.inClan(h)) { humanIn = true; break; }
        for (String[] m; (m = HEARD.poll()) != null; ) {
            if (now < replyAt || !addressed(m[1])) continue; // one reply in flight at a time; small talk is left alone
            Player speaker = Ledger.Wallet.findOnline(m[0].toLowerCase(Locale.ROOT));
            Player b = Companions.clanBot();
            if (speaker == null || b == null || b == speaker) continue;
            List<String> lines = null;
            Companions.asking = true; // answers only: no crew, errand or partner from across the map (as ::ask)
            try { lines = BotChat.Brain.answer(b, BotChat.Persona.of(b), speaker, m[1], true); } catch (Throwable t) { System.out.println("[W49] clan answer: " + t); } finally { Companions.asking = false; }
            if (lines == null || lines.isEmpty()) continue;
            final List<String> out = new ArrayList<>(lines.subList(0, Math.min(2, lines.size())));
            if (BotChat.CASUAL) out.set(0, BotChat.casual(out.get(0), BotChat.Persona.of(b).style, true, RNG));
            int t = clanReplyTicks(RNG, out.get(0).length());
            replyAt = now + t * 600L + 2_000L;
            fire("clan reply", b.getUsername() + " -> " + speaker.getUsername() + " delayMs=" + t * 600);
            final Player bot = b;
            GameWorld.getPulser().submit(new Pulse(t) {
                int i;
                @Override public boolean pulse() {
                    if (!bot.isActive() || i >= out.size()) return true;
                    Companions.clanSay(bot, out.get(i++));
                    setDelay(3);
                    return i >= out.size();
                }
            });
        }
        if (!humanIn) { banterAt = 0; return; }
        if (banterAt == 0) { banterAt = now + banterGapMs(RNG); return; }
        if (now < banterAt) return;
        banterAt = now + banterGapMs(RNG);
        final Player a = Companions.clanBot(), c = Companions.clanBot();
        if (a == null) return;
        final String[] pair = BANTER[RNG.nextInt(BANTER.length)];
        Companions.clanSay(a, pair[0]);
        fire("clan banter", a.getUsername() + ": " + pair[0]);
        if (pair[1] != null && c != null && c != a) GameWorld.getPulser().submit(new Pulse(7 + RNG.nextInt(7)) {
            @Override public boolean pulse() { if (c.isActive()) Companions.clanSay(c, pair[1]); return true; }
        });
    }

    // ------------------------------------------------------------ 5. emoteReact (R-12a)

    static final int WAVE = 863, BOW = 858, DANCE = 866, CRY = 860, BLOW_KISS = 1368, RANGE = 5;
    static final long BOT_COOL_MS = 30_000;
    static final Map<String, Integer> LAST_ANIM = new HashMap<>(); // human -> the animation seen last poll (-1 none)
    static final Map<String, Long> BOT_COOL = new HashMap<>(); // bot -> next allowed reaction

    /** Pure: a bot's answer to a social emote: {animation or -1, line or null}, or null for none. Wave and bow back, dance back half the time. */
    static Object[] react(int anim, Random r) {
        switch (anim) {
            case WAVE: return new Object[]{WAVE, null};
            case BOW: return new Object[]{BOW, null};
            case DANCE: return r.nextInt(2) == 0 ? new Object[]{DANCE, null} : null;
            case CRY: return new Object[]{-1, pick(r, "aw, you ok?", "cheer up", "what's wrong?", "it's not that bad")};
            case BLOW_KISS: return new Object[]{-1, pick(r, "aw shucks", "oh stop it", "lol", "flatterer")};
            default: return null;
        }
    }
    /** Pure: a new emote this poll (a social one that was not already playing last poll). */
    static boolean fresh(int now, Integer last) { return now != -1 && (last == null || last != now) && (now == WAVE || now == BOW || now == DANCE || now == CRY || now == BLOW_KISS); }
    /** Pure: a bot that may react now. */
    static boolean cool(Long until, long now) { return until == null || now >= until; }

    static boolean idle(Player b) {
        if (b == null || !b.isActive() || !b.isArtificial() || Companions.human(b)) return false;
        try {
            if (b.getWalkingQueue().isMoving() || b.inCombat()) return false;
            String k = b.getUsername().toLowerCase(Locale.ROOT);
            return !AfkTasks.RUNNING.containsKey(k) && !Deals.involved(b) && !QuestRunner.active(b);
        } catch (Throwable t) { return false; }
    }

    static void emoteTick(long now) {
        for (Player h : Repository.getPlayers()) {
            if (h == null || !h.isActive() || !Companions.human(h)) continue;
            int id = -1;
            try { if (h.getAnimator().isAnimating() && h.getAnimator().getAnimation() != null) id = h.getAnimator().getAnimation().getId(); } catch (Throwable ignored) { }
            String hk = h.getUsername().toLowerCase(Locale.ROOT);
            Integer last = LAST_ANIM.put(hk, id);
            if (!fresh(id, last)) continue;
            Player best = null; double bd = RANGE + 0.5;
            for (Player b : Repository.getPlayers()) {
                if (b == h || !idle(b) || b.getLocation().getZ() != h.getLocation().getZ()) continue;
                double d = b.getLocation().getDistance(h.getLocation());
                if (d < bd && cool(BOT_COOL.get(b.getUsername()), now)) { bd = d; best = b; }
            }
            if (best == null) continue;
            final Object[] r = react(id, RNG);
            if (r == null) continue;
            final Player bot = best, who = h;
            BOT_COOL.put(bot.getUsername(), now + BOT_COOL_MS);
            int delay = 2 + RNG.nextInt(2); // 1.2-1.8 s
            fire("emoteReact", bot.getUsername() + " -> " + (Scenes.Greet.GUARD ? Scenes.Greet.redact(who) : who.getUsername()) + " anim=" + id + " back=" + r[0] + (r[1] != null ? " line" : ""));
            GameWorld.getPulser().submit(new Pulse(delay) {
                @Override public boolean pulse() {
                    try {
                        if (!bot.isActive()) return true;
                        bot.face(who);
                        if ((Integer) r[0] > 0) Spectacle.anim(bot, (Integer) r[0]);
                        if (r[1] != null) BotChat.say(bot, (String) r[1]);
                        GameWorld.getPulser().submit(new Pulse(4) { @Override public boolean pulse() { try { bot.face(null); } catch (Throwable ignored) { } return true; } });
                    } catch (Throwable ignored) { }
                    return true;
                }
            });
        }
        if (LAST_ANIM.size() > 500) LAST_ANIM.clear();
        if (BOT_COOL.size() > 2000) BOT_COOL.values().removeIf(u -> u < now);
    }

    // ------------------------------------------------------------ startup

    @Override public void startup() {
        if (!ANY) return; // all off: no line, no pulse, no tap
        System.out.println("[W49] on: humanTiming=" + TIMING + " inWorld=" + IN_WORLD + " quietCallout=" + QUIET + " clanChat=" + CLAN + " emoteReact=" + EMOTE);
        if (CLAN) try { tapClan(); } catch (Throwable t) { System.out.println("[W49] clan tap failed: " + t); }
        GameWorld.getPulser().submit(new Pulse(6000) { // a world hour
            @Override public boolean pulse() { System.out.println("[W49] " + hourLine()); return false; }
        });
        if (CLAN && tapped) GameWorld.getPulser().submit(new Pulse(2) {
            @Override public boolean pulse() { try { clanTick(System.currentTimeMillis()); } catch (Throwable t) { System.out.println("[W49] clan: " + t); } return false; }
        });
        if (EMOTE) GameWorld.getPulser().submit(new Pulse(1) {
            @Override public boolean pulse() { try { emoteTick(System.currentTimeMillis()); } catch (Throwable t) { System.out.println("[W49] emote: " + t); } return false; }
        });
    }
}
