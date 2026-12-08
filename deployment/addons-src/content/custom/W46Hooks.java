package content.custom;

import content.global.skill.construction.BuildHotspot;
import content.global.skill.construction.BuildHotspotType;
import content.global.skill.construction.Decoration;
import content.global.skill.construction.Hotspot;
import content.global.skill.construction.HouseLocation;
import content.global.skill.construction.HouseManager;
import content.global.skill.construction.Room;
import content.global.skill.construction.RoomProperties;
import core.game.node.entity.player.Player;
import core.game.node.entity.skill.Skills;
import core.game.node.item.Item;

/**
 * w46-con (-Dbots.con.ladder, default off; the test notes): the engine side of W46Con. Called only behind W46Con.ON
 * (SmartAdventurers: the trip end before planPlankRun, finishShop, MILL_BUILD). No RNG. Coins only leave: Ledger.consume
 * pays the sellers of planks, logs and nails, the sawmill fee is the plank run's own, house and rooms are Wallet.payFee.
 * Nothing is made from nothing: every piece takes its planks out of the bank first, and a removed piece gives nothing back.
 *
 * The bot is NOT moved into its house. The engine's own build (BuildingUtils.buildDecoration) wants the player inside the
 * house's dynamic region, hammer, saw, planks and nails in the pack, and a Scenery object of that region; nothing in the
 * bot stack knows a dynamic region (walker, stuck and rescue rules, bank and teleport distances). So, like W13c, the
 * house's saved Room/Hotspot state is set at the portal: the same fields the build interface sets, the engine's own save.
 */
final class W46Hooks {
    private W46Hooks() { }

    static long gap() { return SmartAdventurers.FAST ? 120_000L : W46Con.GAP_MIN * 60_000L; }
    static int con(Player p) { return p.getSkills().getStaticLevel(Skills.CONSTRUCTION); }
    static boolean hasHouse(HouseManager h) { return h.getLocation() != HouseLocation.NOWHERE; }
    static Room roomAt(HouseManager h, int slot) { return h.getRooms()[0][W46Con.ROOM_X[slot]][W46Con.ROOM_Y[slot]]; }

    // ------------------------------------------------------------------ the turn (trip end, before planPlankRun)

    /** True = this trip end became a ladder run or a walk to the Exchange for one (the caller returns). */
    static boolean plan(SmartAdventurers.Brain b, Player bot, long now) {
        if (!W7cSkills.PLANK_TYPES) { W46Con.needsTypes++; return false; } // nails and the plank levels are that flag's
        if (b.shopAt != null || b.mill != 0 || b.w46Trip > now || W53BoneFix.ON && W53BoneFix.hold(b.bone, bot)) return false; // w53: bone run (bots.con.boneFix)
        int every = SeedFire.has(bot, W46Con.FLAG) ? 1 : W46Con.EVERY;
        if (!b.w46Pending && W46Con.turnDue(++b.w46Count, every, W46Con.offset(bot.getUsername(), every))) { b.w46Pending = true; W46Con.turns++; }
        if (!b.w46Pending || now < b.w46Next) return false;
        if (b.broke() || b.crew != null) return false;
        return run(b, bot, now, true);
    }

    /** Sets up one run (planks banked or bought -> the portal; logs -> the sawmill first), or the walk to the Exchange. */
    static boolean run(SmartAdventurers.Brain b, Player bot, long now, boolean mayTrip) {
        final long hour = now / 3_600_000L;
        if (!W46Con.hourOpen(hour)) { W46Con.capped++; return false; }
        HouseManager h = bot.getHouseManager();
        final long coins = Ledger.Wallet.coins(bot);
        boolean house = hasHouse(h);
        final long houseCost = W46Con.houseCost(house, house && roomAt(h, 0) != null);
        long budget = W46Con.budget(coins, houseCost, W46Con.hourLeft(hour) - houseCost); // review fix 1: the hour must hold the missing house and parlour too
        final int con = con(bot);
        boolean atGE = SmartAdventurers.nearGE(bot);
        int[] ns = new int[W7cSkills.NAILS.length], np = new int[W7cSkills.NAILS.length];
        for (int i = 0; i < ns.length; i++) { ns[i] = MarketBrain.stockOf(W7cSkills.NAILS[i]); np[i] = Math.max(1, Ledger.price(W7cSkills.NAILS[i])); }
        int nailsHeld = W7cHooks.nailsIn(bot.getBank()) + W7cHooks.nailsIn(bot.getInventory());
        int[] plan = null; int rung = -1; boolean trip = false;
        for (int r = W46Con.topRung(con); r >= 0; r--) {
            int per = r == 0 ? W7cSkills.NAILS_PER : 0;
            int bp = bot.getBank().getAmount(W46Con.PLANK[r]), bl = bot.getBank().getAmount(W46Con.LOG[r]);
            int ps = MarketBrain.stockOf(W46Con.PLANK[r]), pp = Ledger.price(W46Con.PLANK[r]), ls = MarketBrain.stockOf(W46Con.LOG[r]), lp = Ledger.price(W46Con.LOG[r]);
            plan = W46Con.supply(atGE, bp, ps, pp, bl, ls, lp, W46Con.FEE[r], per, nailsHeld, ns, np, budget);
            if (plan != null) { rung = r; break; }
            if (!atGE && W46Con.supply(true, bp, ps, pp, bl, ls, lp, W46Con.FEE[r], per, nailsHeld, ns, np, budget) != null) { trip = true; break; }
        }
        if (plan == null) {
            if (trip && mayTrip && geTrip(b, bot, now, con, coins)) return true;
            if (W141Plank.ON) W141Plank.miss(trip, atGE, budget); // w141 (-Dbots.con.plankSupply): why this turn found no planks
            W46Con.noSupply++; b.w46Next = now + gap() / 3; // the turn stays; look again in a while
            return false;
        }
        final int plank = W46Con.PLANK[rung], log = W46Con.LOG[rung], per = rung == 0 ? W7cSkills.NAILS_PER : 0;
        int n = plan[1];
        int gotNails = 0, gotMain = 0; // w54 F15a (-Dbots.con.logFix): the actual fills, printed only with the flag on
        if (plan[5] > 0) { // the nails first: without them the planks are not bought
            int id = W7cSkills.NAILS[plan[4]];
            int got = Ledger.consume(bot, id, plan[5], "nails"); gotNails = got;
            if (got > 0) { Item it = new Item(id, got); if (!bot.getBank().add(it)) SmartAdventurers.Brain.packOrBank(bot, it); W7cSkills.nailsBought += got; }
        }
        if (per > 0) n = Math.min(n, (W7cHooks.nailsIn(bot.getBank()) + W7cHooks.nailsIn(bot.getInventory())) / per);
        if (n >= 1 && plan[0] != W46Con.BANK) {
            int id = plan[0] == W46Con.BUY ? plank : log, want = Math.min(plan[0] == W46Con.BUY ? plan[2] : plan[3], n);
            if (want > 0) {
                int got = Ledger.consume(bot, id, want, "planks"); gotMain = got;
                if (got > 0) { Item it = new Item(id, got); if (!bot.getBank().add(it)) SmartAdventurers.Brain.packOrBank(bot, it); }
            }
        }
        n = Math.min(n, bot.getBank().getAmount(plan[0] == W46Con.MILL ? log : plank));
        final long paid = Math.max(0, coins - Ledger.Wallet.coins(bot));
        if (n < 1) { W46Con.failed++; W46Con.spend(hour, paid); b.w46Next = now + gap(); return false; } // the stock went meanwhile; what was paid for stays banked
        final long fee = plan[0] == W46Con.MILL ? (long) W46Con.FEE[rung] * n : 0;
        W46Con.started(hour, rung, plan[0], paid + fee);
        if (W54Fix.CON_FEE && fee > 0) W54Fix.feeBooked(bot.getUsername(), hour, fee); // w54 F15c (-Dbots.con.feeFix): given back if the walk ends before the mill is paid
        b.millLog = log; b.millPlank = plank; b.millCount = n; b.millStart = now;
        b.mill = plan[0] == W46Con.MILL ? SmartAdventurers.Brain.MILL_WALK : SmartAdventurers.Brain.MILL_HOME;
        b.w46Pending = false; b.w46Next = now + gap();
        final String name = W46Con.RUNG_NAME[rung];
        final boolean saw = plan[0] == W46Con.MILL;
        BotChat.activity(bot, () -> saw ? "taking logs to the sawmill" : "carrying planks to the house");
        if (W54Fix.CON_LOG) W54Fix.conLog(bot.getUsername(), saw ? plan[3] : plan[0] == W46Con.BUY ? plan[2] : 0, gotMain, plan[5], gotNails); // w54 F15a: planned vs actual, only when they differ
        System.out.println("[W46] run " + bot.getUsername() + " " + (saw ? "takes " + n + " logs to the sawmill for " + name + "s (" + (W54Fix.CON_LOG ? gotMain : plan[3]) + " bought, fee " + fee + " gp)"
                : plan[0] == W46Con.BUY ? "buys " + (W54Fix.CON_LOG ? gotMain : plan[2]) + " of " + n + " x " + name + " at the Exchange" : "has " + n + " x " + name + " banked")
                + ((W54Fix.CON_LOG ? gotNails : plan[5]) > 0 ? ", " + (W54Fix.CON_LOG ? gotNails : plan[5]) + " nails bought" : "") + ", " + paid + " gp paid (Construction " + con + ", " + Ledger.Wallet.coins(bot) + " gp left, run " + W46Con.runs + ")");
        return true;
    }

    /** The walk to the Exchange (the shop walk W7cHooks.geTrip uses); atExchange makes the run on arrival. Nothing is bought before that. */
    static boolean geTrip(SmartAdventurers.Brain b, Player bot, long now, int con, long coins) {
        if (!W141Plank.ON) { if (bot.getLocation().getZ() != 0 || bot.getLocation().getDistance(SmartAdventurers.GRAND_EXCHANGE) > W46Con.TRIP_REACH) return false; }
        else if (bot.getLocation().getZ() != 0) { W141Plank.upstairs++; return false; } // w141 (-Dbots.con.plankSupply): the reach is the mainland, the walk's clock its distance
        else if (bot.getLocation().getDistance(SmartAdventurers.GRAND_EXCHANGE) > W141Plank.reach(true, W46Con.TRIP_REACH)) { W141Plank.far++; return false; }
        if (P90.climbOut(bot.getLocation(), SmartAdventurers.GRAND_EXCHANGE) != null) { if (W141Plank.ON) W141Plank.dungeon++; return false; } // not from inside a dungeon
        int hsh = Math.floorMod(bot.getUsername().hashCode(), 25);
        b.shopAt = SmartAdventurers.GRAND_EXCHANGE.transform(hsh % 5 - 2, hsh / 5 - 2, 0); b.shopName = "the Grand Exchange";
        b.shopBuy.clear(); b.pendingJob = null; b.exchangeTrip = false; b.goalTrip = false; b.armourTrip = false;
        b.shopDeadline = now + (SmartAdventurers.FAST ? 180_000 : 480_000); b.shopBest = Double.MAX_VALUE; b.shopStalls = 0;
        if (W141Plank.ON) { double dist = bot.getLocation().getDistance(SmartAdventurers.GRAND_EXCHANGE); if (dist > W46Con.TRIP_REACH) W141Plank.longWalks++; b.shopDeadline = now + W141Plank.deadline(dist, SmartAdventurers.FAST, SmartAdventurers.FAST ? 180_000 : 480_000); } // w141: a long walk gets a longer clock
        b.w46Trip = b.shopDeadline; b.w46Next = now + gap() / 3; W46Con.trips++;
        BotChat.activity(bot, () -> "off to the Grand Exchange for planks");
        System.out.println("[W46] trip " + bot.getUsername() + " -> the Grand Exchange for planks (Construction " + con + ", " + coins + " gp)");
        return true;
    }

    /** finishShop's step while a ladder walk is open. True = this was that walk's arrival; false = some other shop, or too late: the usual finishShop. */
    static boolean atExchange(SmartAdventurers.Brain b, Player bot, long now) {
        long until = b.w46Trip; b.w46Trip = 0;
        if (now > until + 60_000 || !SmartAdventurers.nearGE(bot) || !"the Grand Exchange".equals(b.shopName) || !b.shopBuy.isEmpty() || b.pendingJob != null) return false;
        b.shopAt = null; b.nextThink = now + 3_000;
        if (!run(b, bot, now, false)) BotChat.clearActivity(bot);
        return true;
    }

    // ------------------------------------------------------------------ the build (MILL_BUILD, at the portal)

    /**
     * Review fix 2: a new room goes into the house's saved room grid and nowhere else. BuildingUtils.buildRoom ends in
     * HouseManager.reload, which builds the dynamic house region and sets a teleport into it; a bot must never be sent there.
     * The same two grid entries buildRoom writes are set here: the room, and its roof on the floor above (W46Con.roofOf).
     */
    static Room addRoom(HouseManager h, int slot) {
        Room nr = new Room(RoomProperties.valueOf(W46Con.ROOMS[slot]));
        nr.configure(h.getStyle());
        h.getRooms()[0][W46Con.ROOM_X[slot]][W46Con.ROOM_Y[slot]] = nr;
        Room roof = new Room(RoomProperties.valueOf(W46Con.roofOf(nr.getExits())));
        roof.configure(h.getStyle());
        h.getRooms()[1][W46Con.ROOM_X[slot]][W46Con.ROOM_Y[slot]] = roof;
        return nr;
    }

    /** May the ladder use this hotspot: a single piece or a set built as one, and not the chair bots.con.hotspot keeps. */
    static boolean usable(BuildHotspot bh) {
        return bh != null && (bh.getType() == BuildHotspotType.INDIVIDUAL || bh.getType() == BuildHotspotType.RECURSIVE) && !W46Con.HOTSPOT_SKIP.equals(bh.name());
    }

    /**
     * The pieces one room offers for one plank, from the engine's own tables: {hotspot index, decoration index, planks,
     * level, xp} for every usable hotspot (the first of a set) and every decoration made of that plank alone.
     */
    static int[][] pieces(Hotspot[] spots, int plank) {
        java.util.List<int[]> out = new java.util.ArrayList<>();
        java.util.Set<BuildHotspot> seen = new java.util.HashSet<>();
        if (spots != null) for (int i = 0; i < spots.length; i++) {
            BuildHotspot bh = spots[i] == null ? null : spots[i].getHotspot();
            if (!usable(bh) || !seen.add(bh)) continue;
            Decoration[] decos = bh.getDecorations();
            for (int d = 0; d < decos.length; d++) {
                Item[] it = decos[d].getItems();
                if (it == null || it.length != 1 || it[0].getId() != plank || decos[d].getExperience() <= 0) continue;
                out.add(new int[]{i, d, it[0].getAmount(), decos[d].getLevel(), decos[d].getExperience()});
            }
        }
        return out.toArray(new int[0][]);
    }

    /** {planks, level, xp} of pieces() rows, for W46Con.pickPiece. */
    static int[][] rows(int[][] pieces) { int[][] r = new int[pieces.length][]; for (int i = 0; i < r.length; i++) r[i] = new int[]{pieces[i][2], pieces[i][3], pieces[i][4]}; return r; }

    /**
     * Called from SmartAdventurers.Brain MILL_BUILD (flag on only) after its nails are taken and W13c had its chair, before the
     * rest of the planks is used the old way. Builds furniture in the bot's house until fewer planks are left than any piece
     * takes; returns the planks used (0 = nothing done: no house and no coins for one, or no piece for this plank and level).
     */
    static int furnish(Player p, int plank, int build) {
        if (!W7cSkills.PLANK_TYPES || p == null || build <= 0 || W46Con.rungOf(plank) < 0) return 0;
        final long hour = System.currentTimeMillis() / 3_600_000L;
        HouseManager h = p.getHouseManager();
        if (!hasHouse(h)) {
            if (!W46Con.mayPay(Ledger.Wallet.coins(p), W46Con.HOUSE_GP, W46Con.hourLeft(hour)) || !Ledger.Wallet.payFee(p, W46Con.HOUSE_GP, "house")) { W46Con.noHouse++; return 0; } // review fix 1: under the hour cap, asked before paying
            h.createNewHouseAt(HouseLocation.RIMMINGTON); W46Con.houses++; W46Con.spend(hour, W46Con.HOUSE_GP);
        }
        final int con0 = con(p);
        int left = Math.min(build, p.getBank().getAmount(plank)), used = 0, removed = 0, n = 0; long xp = 0;
        java.util.Map<String, Integer> made = new java.util.LinkedHashMap<>();
        for (int guard = 0; guard < 64 && left > 0; guard++) {
            int con = con(p); long coins = Ledger.Wallet.coins(p);
            int slot = -1, pick = -1, bestXp = 0, bestLvl = 0; int[][] pieces = null; boolean buy = false;
            for (int s = 0; s < W46Con.ROOMS.length; s++) {
                RoomProperties rp = RoomProperties.valueOf(W46Con.ROOMS[s]);
                Room room = roomAt(h, s);
                if (room != null && room.getProperties() != rp) continue; // something else stands there
                if (s > 0 && roomAt(h, 0) == null) continue; // the parlour comes first (it joins the garden)
                if (room == null && !(W46Con.roomAllowed(s, W46Con.ROOMS_ON) && W46Con.mayPay(coins, rp.getCost(), W46Con.hourLeft(hour)) && (s == 0 || W46Con.roomOk(con, rp.getLevel(), coins, rp.getCost())))) continue; // review fix 1: kitchen and dining room only with .rooms; every room under the hour cap
                int[][] ps = pieces(room != null ? room.getHotspots() : rp.getHotspots(), plank);
                int i = W46Con.pickPiece(rows(ps), left, con);
                if (i < 0) continue;
                // an owned room wins a tie: a room is only bought for a better piece
                if (slot < 0 || ps[i][4] > bestXp || ps[i][4] == bestXp && ps[i][3] > bestLvl && room != null) { slot = s; pick = i; pieces = ps; bestXp = ps[i][4]; bestLvl = ps[i][3]; buy = room == null; }
            }
            if (slot < 0) break;
            RoomProperties rp = RoomProperties.valueOf(W46Con.ROOMS[slot]);
            if (buy) {
                String what = rp.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
                if (!Ledger.Wallet.payFee(p, rp.getCost(), what)) { W46Con.failed++; break; }
                addRoom(h, slot);
                W46Con.rooms++; W46Con.spend(hour, rp.getCost());
                System.out.println("[W46] room " + p.getUsername() + " adds a " + what + " to its house for " + rp.getCost() + " gp (Construction " + con + ")");
                if (roomAt(h, slot) == null || roomAt(h, slot).getProperties() != rp) { W46Con.failed++; break; }
                continue; // choose again, now from the room's own hotspots
            }
            Room room = roomAt(h, slot);
            Hotspot hs = room.getHotspots()[pieces[pick][0]];
            BuildHotspot bh = hs.getHotspot();
            Decoration d = bh.getDecorations()[pieces[pick][1]];
            int need = pieces[pick][2];
            if (!p.getBank().remove(new Item(plank, need))) { W46Con.failed++; break; }
            boolean set = bh.getType() == BuildHotspotType.RECURSIVE;
            if (hs.getDecorationIndex() > -1) { if (set) room.setAllDecorationIndex(-1, bh); else hs.setDecorationIndex(-1); removed++; } // the old piece goes; nothing comes back
            if (set) room.setAllDecorationIndex(pieces[pick][1], bh); else hs.setDecorationIndex(pieces[pick][1]);
            try { p.getSkills().addExperience(Skills.CONSTRUCTION, d.getExperience(), true); } catch (Throwable ignored) { }
            left -= need; used += need; n++; xp += d.getExperience();
            made.merge(d.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '), 1, Integer::sum);
        }
        if (n == 0) return 0;
        W46Con.built++; W46Con.pieces += n; W46Con.removed += removed; W46Con.planks += used; W46Con.xp += xp;
        SmartAdventurers.Brain.PLANKS_BUILT += used;
        StringBuilder what = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : made.entrySet()) what.append(what.length() == 0 ? "" : ", ").append(e.getValue()).append(" x ").append(e.getKey());
        System.out.println("[W46] ladder " + p.getUsername() + " built " + what + " in its house (" + used + " " + W46Con.RUNG_NAME[W46Con.rungOf(plank)] + "s, " + xp + " xp, Construction " + con0 + " -> " + con(p) + ", removed " + removed + ")");
        return used;
    }
}
