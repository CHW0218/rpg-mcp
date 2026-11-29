package lore.strategic.war;

import java.util.ArrayList;
import java.util.List;
import lore.strategic.model.Army;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Rounding;
import lore.strategic.model.Season;
import lore.strategic.model.SiegeProgress;
import lore.strategic.model.World;
import lore.strategic.shared.Armies;
import lore.strategic.shared.Relations;

/** Tick step 8 (spec 8.3): sieges begin, progress, reset and complete. */
public final class Sieges {
	private Sieges() {
	}

	/** The besieging realm and its side's armies in a province. */
	private record Besiegers(int realm, List<Army> armies) {
	}

	public static void monthly(World w) {
		for (Province p : w.provinces) {
			step(w, p);
		}
	}

	/** One province's month: progress +1, half in winter, and 1% attrition, or the siege resets. */
	public static void step(World w, Province p) {
		Besiegers besiegers = besiegers(w, p);
		if (besiegers == null) {
			p.siege = null;
			return;
		}
		if (p.siege == null || p.siege.besieger != besiegers.realm()) {
			p.siege = new SiegeProgress(besiegers.realm());
		}
		boolean winter = w.season() == Season.WINTER;
		p.siege.half ^= winter;
		if (!winter || !p.siege.half) {
			p.siege.months++;
		}
		for (Army a : besiegers.armies()) {
			Armies.lose(w, a, Rounding.loss(a.size, WarTuning.SIEGE_ATTRITION));
		}
		Realm besieger = w.realm(besiegers.realm());
		if (!besieger.alive) {
			p.siege = null;
		} else if (p.siege.months >= monthsRequired(p, besieger)) {
			SiegeEnd.fall(w, p, besieger, p.siege.months);
		}
	}

	private static int monthsRequired(Province p, Realm besieger) {
		if (besieger.rebellion != null) {
			return Siege.rebelMonthsRequired(p.fort);
		}
		// A town that is a core of both sides is no easier for either (diagnosis of towns retaken).
		return Siege.monthsRequired(p.fort, p.cores.contains(besieger.id) && !p.cores.contains(p.controller));
	}

	/**
	 * The side besieging a province, or null: armies hostile to its controller, with no army
	 * hostile to them there, whose summed size is at least the size needed (rebels besiege the
	 * province they rose in whatever their size). The besieging realm is the one already besieging,
	 * if it still has an army there, else the lowest realm id among them.
	 */
	private static Besiegers besiegers(World w, Province p) {
		if (!w.alive(p.controller)) {
			return null;
		}
		int besieger = World.NONE;
		boolean incumbent = false;
		for (Army a : w.armiesAt(p.id)) {
			if (mayBesiege(w, a, p)) {
				int acting = Relations.acting(w, a);
				incumbent |= p.siege != null && p.siege.besieger == acting;
				besieger = besieger == World.NONE ? acting : Math.min(besieger, acting);
			}
		}
		if (besieger == World.NONE) {
			return null;
		}
		besieger = incumbent ? p.siege.besieger : besieger;
		List<Army> side = new ArrayList<>();
		int size = 0;
		for (Army a : w.armiesAt(p.id)) {
			int acting = Relations.acting(w, a);
			if (Relations.hostile(w, acting, besieger)) {
				return null;
			}
			if (Relations.friendly(w, acting, besieger) && mayBesiege(w, a, p)) {
				side.add(a);
				size += a.size;
			}
		}
		boolean bigEnough = size >= Siege.sizeNeeded(p.fort) || w.realm(besieger).rebellion != null;
		return bigEnough ? new Besiegers(besieger, side) : null;
	}

	/**
	 * An army may besiege a province whose controller it is hostile to. A company besieges only for
	 * an employer, and rebels only the province they rose in.
	 */
	private static boolean mayBesiege(World w, Army a, Province p) {
		Realm acting = w.realm(Relations.acting(w, a));
		if (acting.kind == RealmKind.COMPANY || (acting.rebellion != null && acting.rebellion.home != p.id)) {
			return false;
		}
		return Relations.hostile(w, acting.id, p.controller);
	}
}
