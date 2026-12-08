package content.custom;

/**
 * w92 (-Dbots.magic.enchant.heldRunes, default off; the test notes): Magic lever M2, the enchant cost rule.
 * W8 enchant prices a cast as amulet + cosmic + element x per-cast and skips when a quarter of (coins - 300) is under
 * that ("skipped: coins"), even when the mage already holds the cosmic runes (pack + bank) or wields the staff of the
 * cast's element. With the flag on, cosmic runes the mage holds for at least one cast, or the element its worn staff gives
 * (W6Magic.staffRune), is priced 0 and is not bought: held runes are taken from its own bank (then pack), the staff's
 * element is not used up, and the cast count is capped at what the held cosmic covers (no top-up buy). Held ELEMENT
 * runes are never free (review gonogo 4: they are a combat mage's spell runes; t99 leaves them alone). Pure: no engine import.
 * Flag off: nothing here runs; the hourly [W8] line is unchanged (TestW92EnchHeld F2).
 */
final class W92EnchHeld {
    private W92EnchHeld() { }

    static final boolean ON = Boolean.getBoolean("bots.magic.enchant.heldRunes");
    /** enchHeld: casts done with a held or staff rune; enchHeldSaved: gp the old rule would have priced for those runes (per cast done); enchStaff: casts the staff paid the element for; enchCoinSkip: n = 0 on coins, flag on. */
    static volatile int enchHeld, enchStaff, enchCoinSkip;
    static volatile long enchHeldSaved;

    /** One cast's rune plan. cosHeld / elemHeld: held for at least one cast (priced 0, not bought); elemStaff: the worn staff gives the element. */
    static final class Plan {
        final long unit, offUnit; final boolean cosHeld, elemHeld, elemStaff; final int cosHave, elemHave, perCast;
        Plan(long unit, long offUnit, boolean cosHeld, boolean elemHeld, boolean elemStaff, int cosHave, int elemHave, int perCast) {
            this.unit = unit; this.offUnit = offUnit; this.cosHeld = cosHeld; this.elemHeld = elemHeld; this.elemStaff = elemStaff;
            this.cosHave = cosHave; this.elemHave = elemHave; this.perCast = perCast;
        }
        /** n capped at the casts the held runes cover (the staff covers any number). */
        int cap(int n) {
            if (cosHeld) n = Math.min(n, cosHave);
            if (elemHeld && !elemStaff) n = Math.min(n, elemHave / Math.max(1, perCast));
            return Math.max(0, n);
        }
        /** This rune is not bought (held or given by the staff). */
        boolean free(int rune, int cosmic, int elem) { return rune == cosmic ? cosHeld : rune == elem && (elemHeld || elemStaff); }
        /** gp per cast the old rule priced that this one does not. */
        long savedPerCast() { return Math.max(0, offUnit - unit); }
        boolean any() { return cosHeld || elemHeld || elemStaff; }
    }

    /**
     * The plan: amulet + the runes it must still buy. cosHave / elemHave = pack + bank counts; staffRune = W6Magic.staffRune(worn weapon).
     * Prices as W8 enchant reads them (chargePrice of the amulet, eitherPrice of each rune).
     */
    static Plan plan(long amuletPrice, long cosmicPrice, long elemPrice, int elem, int perCast, int cosHave, int elemHave, int staffRune) {
        long off = amuletPrice + cosmicPrice + elemPrice * perCast;
        boolean cos = cosHave >= 1, staff = staffRune != 0 && staffRune == elem, el = false; // gonogo 4: held ELEMENT runes are a combat mage's spell runes: never free (only cosmic + the staff element)
        long unit = amuletPrice + (cos ? 0 : cosmicPrice) + (staff || el ? 0 : elemPrice * perCast);
        return new Plan(unit, off, cos, el, staff, Math.max(0, cosHave), Math.max(0, elemHave), perCast);
    }

    /** The n = 0 limit was coins (the stock floor and the hour cap both had room): enchQty's own order. */
    static boolean coinLimit(int stockRow, int hourUsed) { return stockRow - W8Polish.ENCH_STOCK_LEFT >= 1 && W8Polish.ENCH_HOUR - hourUsed >= 1; }

    static synchronized void done(Plan p, int got) {
        if (p == null || got <= 0 || !p.any()) return;
        enchHeld += got; if (p.elemStaff) enchStaff += got; enchHeldSaved += p.savedPerCast() * got;
    }

    /** The [W8] hourly line's suffix, flag on only. */
    static String tail() { return " enchHeld=" + enchHeld + " enchHeldSaved=" + enchHeldSaved + " enchStaff=" + enchStaff + " enchCoinSkip=" + enchCoinSkip; }
}
