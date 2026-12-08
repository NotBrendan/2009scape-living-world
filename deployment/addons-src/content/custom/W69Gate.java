package content.custom;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import core.game.node.entity.player.Player;
import core.game.node.entity.skill.Skills;
import core.game.world.map.Location;

/**
 * w69-levgate (the test notes): two default-off switches for the Canifis "Lev" loop of the q104 pairs (bots.jobLevelFloor
 * on: 7 Lev hunts, 18 stucks, 11 of them in Morytania). Static init only reads system properties; the hour line's daemon timer
 * starts only with a w69 flag on. With both flags off no hook body runs: no line, no counter, no field written, no RNG draw
 * (neither rule draws RNG on or off).
 *
 *   bots.hunt.reachGate    a hunt is rated at its REAL danger: the strongest form its drop-table family takes that is never
 *                          placed in the world (a Canifis citizen, listed 24, fights as a level 88 Werewolf), with a small name
 *                          table as the offline fallback. Such a hunt needs combat real+12 at 80+ (1.3x+5 below) and Prayer 43
 *                          at 80+. And a hunt whose spot has no walking route to the bot's home (across the Salve: Morytania's
 *                          surface is its own grid piece) needs the fare for the whole round trip plus a reserve in coins
 *                          BEFORE it is offered: 2 fares from the home side, 1 when the bot already stands on the spot's side.
 *   bots.safe.strandedHome an idle bot in Morytania (or under it: the Paterdomus basement) whose home is west and whose coins
 *                          are under fare + reserve (the level at which chooseJob refuses every job west, Preflight A2) goes
 *                          home before it picks anything: one paid long-teleport to its home town if it holds the fare, else
 *                          the free Lumbridge home teleport (AfkTasks.Runner.homeTeleport, 30 min of its own; off with
 *                          -Dbots.safe.strandedHome.free=false, then the Watchdog rescue applies as before). Once per
 *                          bots.safe.strandedHome.min minutes (30) per bot.
 */
final class W69Gate {
    private W69Gate() { }

    /** w80 (the test notes): -Dbots.jobLevelFloor carries this gate (its q104 stucks were the ungated Lev trip), unless
     *  -Dbots.jobLevelFloor.reach=false. With bots.jobLevelFloor off REACH is bots.hunt.reachGate alone, as in train-94. */
    static final boolean REACH = reachOn(Boolean.getBoolean("bots.hunt.reachGate"), Boolean.getBoolean("bots.jobLevelFloor"), System.getProperty("bots.jobLevelFloor.reach"));
    /** Pure: the gate is on by its own flag, or by the job-level floor unless that one is told not to carry it. */
    static boolean reachOn(boolean reachFlag, boolean floorFlag, String floorReach) { return reachFlag || floorFlag && !"false".equals(floorReach); }
    static final boolean STRANDED = Boolean.getBoolean("bots.safe.strandedHome");
    static final boolean STRANDED_FREE = !"false".equals(System.getProperty("bots.safe.strandedHome.free"));
    static final boolean ANY = REACH || STRANDED;
    /** w71 D2: -Dbots.hunt.reachGate.family=false keeps only the form table (the switch-off if a boot shows a wrong family raise). */
    static final boolean FAMILY = !"false".equals(System.getProperty("bots.hunt.reachGate.family"));

    /** Coins kept on top of the fares (the figure chooseJob's Salve and Preflight rules use). */
    static final long RESERVE = Math.max(0, Long.getLong("bots.hunt.reachGate.reserve", 200L));
    /** Combat over the real level a hunt of real level 80+ needs. */
    static final int MARGIN = Math.max(0, Integer.getInteger("bots.hunt.reachGate.margin", 12));
    static final int PRAYER_FROM = 80, PRAYER_NEED = 43;
    static final long STRAND_MS = Math.max(1, Integer.getInteger("bots.safe.strandedHome.min", 30)) * 60_000L;
    /** A skip line once per bot and hunt in this many ms (the filter runs on every job choice). */
    static final long QUIET_MS = 30 * 60_000L;

    /** Morytania's surface box (Preflight's, inlined constants). */
    static final int X0 = Preflight.MORY_X0, X1 = Preflight.MORY_X1, Y0 = Preflight.MORY_Y0, Y1 = Preflight.MORY_Y1;
    static final int LUMBRIDGE_X = 3222, LUMBRIDGE_Y = 3218;

    static volatile int reachSkip, reachDanger, reachFare, reachLines, raised, strandPaid, strandFree, strandLeft, strandLines;
    static volatile long strandGp;
    /** w71 D2/D3: raises by the family rule alone (no table row), their list for the boot line; hooks that threw. */
    static volatile int raisedFamily, raisedTable, hookErrors;
    static final StringBuilder FAMILY_RAISED = new StringBuilder();

    static final Map<String, Long> QUIET = new ConcurrentHashMap<>();
    static final Map<String, Long> LAST = new ConcurrentHashMap<>();

    static {
        if (ANY) { // the hour line only with a lane flag on (own daemon timer, as W56Follow)
            long ms = Long.getLong("w69.hourMs", Boolean.getBoolean("traders.fast") ? 120_000L : 3_600_000L);
            java.util.Timer t = new java.util.Timer("w69-hour", true);
            t.schedule(new java.util.TimerTask() { @Override public void run() { try { System.out.println(hourLine()); } catch (Throwable ignored) { } } }, ms, ms);
        }
    }

    static String flags() { return (REACH ? "R" : "-") + (STRANDED ? "S" : "-") + (STRANDED && STRANDED_FREE ? "F" : "-"); }
    static String hourLine() {
        return "[W69] hour: reachSkip=" + reachSkip + " reachDanger=" + reachDanger + " reachFare=" + reachFare + " raised=" + raised
                + " strandPaid=" + strandPaid + " strandGp=" + strandGp + " strandFree=" + strandFree + " strandLeft=" + strandLeft + " hookErrors=" + hookErrors + " flags=" + flags();
    }

    // ------------------------------------------------------------------ 1 bots.hunt.reachGate

    /** Offline fallback: monsters that fight in another form than the one the spawn file lists. Lower-case name -> the form's combat level. */
    static final Map<String, Integer> FORMS = new HashMap<>();
    static {
        for (String n : new String[]{"boris", "imre", "yuri", "joseph", "nikolai", "eduard", "lev", "georgy", "svetlana", "irina", "alexis", "milla",
                "galina", "sofiya", "ksenia", "yadviga", "nikita", "vera", "zoja", "liliya"}) FORMS.put(n, 88); // Canifis citizens 6026-6045 -> Werewolf 6006-6025
    }

    /** Pure: the table's level for a hunt's target names, 0 = none of them changes form. */
    static int tableLevel(String[] names) {
        int best = 0;
        if (names != null) for (String n : names) { Integer l = n == null ? null : FORMS.get(n.toLowerCase(Locale.ROOT)); if (l != null && l > best) best = l; }
        return best;
    }

    /** Pure: a hunt's real danger: its listed level, the table's, or its strongest never-spawned family form's (0 = none). */
    static int realLevel(String[] names, int listed, int unspawnedForm) { return Math.max(listed, Math.max(tableLevel(names), unspawnedForm)); }

    /**
     * w71 D2, pure (HuntMap.build's family rule, moved here so a test runs it): the strongest attackable family member the spawn
     * file never places and whose name is not among the hunt's targets; 0 = none. attackName gives an id's name when it exists
     * and can be attacked, else null; outName[0] gets the form's name.
     */
    static int unspawnedForm(java.util.Collection<Integer> family, java.util.Set<Integer> placed, java.util.Set<String> names,
                             java.util.function.IntFunction<String> attackName, java.util.function.IntUnaryOperator level, String[] outName) {
        int ul = 0; String un = null;
        if (family != null) for (int id : family) {
            if (placed != null && placed.contains(id)) continue;
            String n = attackName.apply(id);
            if (n == null || names != null && names.contains(n)) continue;
            int l = level.applyAsInt(id);
            if (l > ul) { ul = l; un = n; }
        }
        if (outName != null && outName.length > 0) outName[0] = un;
        return ul;
    }

    /** w71 D3: a hook's body run so that nothing it throws reaches the bot's think: counted, one line per hook, false = as with the flag off. */
    static boolean guarded(String where, java.util.function.BooleanSupplier body) {
        try { return body.getAsBoolean(); }
        catch (Throwable t) {
            hookErrors++;
            if (QUIET.putIfAbsent("err|" + where, System.currentTimeMillis()) == null) System.out.println("[W69] hook " + where + " failed, treated as flag off (logged once): " + t);
            return false;
        }
    }

    /** Pure: the combat a hunt of that real level needs: the hunt list's 1.3x + 5 below 80, at 80+ the level plus the margin and never under the list's 90. */
    static int needCombat(int real, int margin) { return real >= PRAYER_FROM ? Math.max(90, real + margin) : Math.max(3, (int) (real * 1.3) + 5); }

    /** Pure: is (x, y) in Morytania, on the surface or under it (dungeons sit 6400 north of the ground above)? */
    static boolean mory(int x, int y) { int yy = y > 6400 ? y - 6400 : y; return x >= X0 && x <= X1 && yy >= Y0 && yy <= Y1; }

    /** Pure: no walking route either way between the two tiles: one is across the Salve from the other. */
    static boolean cut(int ax, int ay, int bx, int by) { return mory(ax, ay) != mory(bx, by); }

    /** Pure: what the round trip costs in coins before the hunt is offered: one fare home when the bot stands on the spot's side, two from the home side. */
    static long tripNeed(boolean botAtSpotSide, long fare, long reserve) { return (botAtSpotSide ? 1 : 2) * fare + reserve; }

    /**
     * Pure: why this hunt is not offered, or null. cut = the spot has no walking route to the bot's home; botAtSpotSide = the bot
     * stands on the spot's side of that cut; listed / real = the hunt's level in the list and its real danger.
     */
    static String reachWhy(boolean on, boolean cut, boolean botAtSpotSide, long coins, long fare, long reserve, int listed, int real, int combat, int prayer, int margin) {
        if (!on) return null;
        int r = Math.max(listed, real);
        if (r > listed || cut) {
            int need = needCombat(r, margin);
            if (r > listed && combat < need) return "danger: fights at level " + r + ", listed " + listed + ", needs combat " + need + ", has " + combat;
            if (r > listed && r >= PRAYER_FROM && prayer < PRAYER_NEED) return "danger: fights at level " + r + ", listed " + listed + ", needs Prayer " + PRAYER_NEED + ", has " + prayer;
            if (cut && combat < need) return "danger: level " + r + " with no walk home needs combat " + need + ", has " + combat;
        }
        if (cut) {
            long need = tripNeed(botAtSpotSide, fare, reserve);
            if (coins < need) return "fare: no walking route home, the " + (botAtSpotSide ? "trip home" : "round trip") + " needs " + need + " gp, has " + coins;
        }
        return null;
    }

    static int[] homeXY(int home) {
        try { BotLife.Town[] t = BotLife.Town.values(); if (home >= 0 && home < t.length && t[home].spot != null) return new int[]{t[home].spot.getX(), t[home].spot.getY()}; } catch (Throwable ignored) { }
        return new int[]{LUMBRIDGE_X, LUMBRIDGE_Y};
    }

    /** The decision with its line and counters; pure on the figures (the test calls it). count = a job choice (able() asks without counting). */
    static boolean reachGate(String bot, String hunt, boolean cut, boolean botAtSpotSide, long coins, long fare, int listed, int real, int combat, int prayer, boolean count) {
        String why = reachWhy(true, cut, botAtSpotSide, coins, fare, RESERVE, listed, real, combat, prayer, MARGIN);
        if (why == null) return false;
        if (count) {
            reachSkip++;
            if (why.startsWith("fare")) reachFare++; else reachDanger++;
            long now = System.currentTimeMillis();
            String k = bot + "|" + hunt;
            Long last = QUIET.get(k);
            if (last == null || now - last >= QUIET_MS) {
                QUIET.put(k, now); reachLines++;
                System.out.println("[W69] reachGate " + bot + " skips " + hunt + " (" + why + ")");
            }
        }
        return true;
    }

    /** chooseJob's and able()'s hook (flag on only): true = this hunt is not for this bot now. */
    static boolean reachSkip(Player bot, HuntMap.Hunt h, String label, int combat, int home, boolean count) {
        return guarded("reachSkip", () -> reachSkip0(bot, h, label, combat, home, count)); // w71 D3
    }
    static boolean reachSkip0(Player bot, HuntMap.Hunt h, String label, int combat, int home, boolean count) {
        if (bot == null || h == null || h.spot == null) return false;
        int[] hm = homeXY(home);
        boolean cut = cut(h.spot.getX(), h.spot.getY(), hm[0], hm[1]);
        int real = Math.max(h.npcLevel, h.realLevel);
        if (!cut && real <= h.npcLevel) return false; // an ordinary hunt: nothing read, nothing counted
        Location here = bot.getLocation();
        boolean there = here != null && !cut(h.spot.getX(), h.spot.getY(), here.getX(), here.getY());
        return reachGate(bot.getUsername(), label, cut, there, Ledger.Wallet.coins(bot), Preflight.fare(), h.npcLevel, real, combat, bot.getSkills().getStaticLevel(Skills.PRAYER), count);
    }

    /** HuntMap.build's line (flag on only): a hunt whose real level is over its listed one. */
    static void raised(String name, int listed, int real, String form, Location spot) { raised(name, listed, real, form, spot, true); }
    /** byTable = the form table alone gives this level (an expected raise); false = only the family rule does (w71 D2: to be read and explained). */
    static void raised(String name, int listed, int real, String form, Location spot, boolean byTable) {
        raised++;
        if (byTable) raisedTable++; else { raisedFamily++; synchronized (FAMILY_RAISED) { if (FAMILY_RAISED.length() < 1500) FAMILY_RAISED.append(FAMILY_RAISED.length() > 0 ? "; " : "").append(name).append(' ').append(listed).append("->").append(real).append(" as ").append(form); } }
        System.out.println("[W69] reachGate rates " + name + " at " + spot + " as level " + real + " (listed " + listed + (form != null ? ", fights as " + form : ", form table") + ")");
    }

    /** w71 D2, HuntMap.build's last line (flag on only): every hunt rated over its listed level, the family-rule-only ones by name. */
    static String ratedLine(int hunts) {
        String list; synchronized (FAMILY_RAISED) { list = FAMILY_RAISED.toString(); }
        return "[W69] reachGate rated " + raised + " of " + hunts + " hunts over their listed level: " + raisedTable + " by the form table, " + raisedFamily
                + " by the family rule alone" + (raisedFamily > 0 ? " [" + list + "]" : "") + (FAMILY ? "" : " (family rule off)");
    }

    // ------------------------------------------------------------------ 2 bots.safe.strandedHome

    static final int NONE = 0, PAID = 1, FREE = 2, LEFT = 3;

    /**
     * Pure: what an idle bot does. NONE = not stranded (not in Morytania, at home there, can pay its own way west, or moved
     * inside the cooldown); PAID = the fare home; FREE = the free home teleport; LEFT = stranded, no fare and the free way is
     * off: left to the Watchdog rescue.
     */
    static int strandAct(boolean on, boolean free, boolean hereMory, boolean homeMory, long coins, long fare, long reserve, long lastMs, long now, long coolMs) {
        if (!on || !hereMory || homeMory) return NONE;
        if (coins >= fare + reserve) return NONE; // chooseJob still offers jobs west and the runner pays (Preflight A2)
        if (lastMs > 0 && now - lastMs < coolMs) return NONE;
        if (coins >= fare) return PAID;
        return free ? FREE : LEFT;
    }

    /** Brain.think's hook (flag on only), before an idle bot picks an errand, a quest or a job: true = it went home this think. */
    static boolean strandedHome(Player bot, int home) {
        return guarded("strandedHome", () -> strandedHome0(bot, home)); // w71 D3
    }
    static boolean strandedHome0(Player bot, int home) {
        if (bot == null || !bot.isArtificial()) return false;
        Location here = bot.getLocation();
        if (here == null || !mory(here.getX(), here.getY())) return false;
        int[] hm = homeXY(home);
        String key = bot.getUsername().toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis(), coins = Ledger.Wallet.coins(bot), fare = Preflight.fare();
        int act = strandAct(true, STRANDED_FREE, true, mory(hm[0], hm[1]), coins, fare, RESERVE, LAST.getOrDefault(key, 0L), now, STRAND_MS);
        if (act == NONE) return false;
        if (act == PAID) {
            if (Ledger.Wallet.payTeleport(bot, "stranded-home")) {
                Location to = Location.create(hm[0], hm[1], 0), land = null;
                try { land = Watchdog.landing(to); } catch (Throwable ignored) { }
                long paid = coins - Ledger.Wallet.coins(bot);
                LAST.put(key, now); strandPaid++; strandGp += Math.max(0, paid); strandLines++;
                System.out.println("[W69] strandedHome " + bot.getUsername() + " paid " + paid + " gp home from " + here + " to " + (land != null ? land : to) + " (coins " + coins + " under " + (fare + RESERVE) + ": no job west would be offered)");
                Spectacle.teleport(bot, land != null ? land : to);
                return true;
            }
            act = STRANDED_FREE ? FREE : LEFT; // the fare could not be taken after all
        }
        if (act == FREE && AfkTasks.Runner.homeTeleport(bot)) {
            LAST.put(key, now); strandFree++; strandLines++;
            System.out.println("[W69] strandedHome " + bot.getUsername() + " free home teleport from " + here + " (coins " + coins + " under the fare " + fare + ")");
            return true;
        }
        Long q = QUIET.get("strand|" + key);
        if (q == null || now - q >= QUIET_MS) { // counted with its line: an idle bot thinks every few seconds
            QUIET.put("strand|" + key, now); strandLeft++; strandLines++;
            System.out.println("[W69] strandedHome " + bot.getUsername() + " left to the rescue at " + here + " (coins " + coins + " under the fare " + fare + ", " + (act == FREE ? "home teleport on cooldown" : "free way off") + ")");
        }
        return false;
    }
}
