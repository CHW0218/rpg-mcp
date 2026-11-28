package lore.strategic.troubles;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import lore.strategic.model.ComponentKey;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.Season;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Changes;
import lore.strategic.shared.CompanyRoster;
import lore.strategic.shared.Realms;
import lore.strategic.shared.Relations;

/** How troubles begin, weigh on a province and end (code design stage 4, section 2). */
public final class Troubles {
	@SuppressWarnings("unchecked")
	private static final ComponentKey<List<Trouble>> TROUBLES = (ComponentKey<List<Trouble>>) (ComponentKey<?>) new ComponentKey<>(
			List.class);

	private Troubles() {
	}

	/** The troubles standing in a province, at most one of each kind, in the order they began. */
	public static List<Trouble> of(Province p) {
		List<Trouble> troubles = p.components.get(TROUBLES);
		return troubles == null ? List.of() : List.copyOf(troubles);
	}

	/**
	 * Yearly, for each owned province outside the deep wild: one roll to end each trouble at least
	 * 12 months old, by an idle company within 6 road days if the roll falls in the share each such
	 * company adds (code design stage 10, section 1).
	 */
	public static void yearly(World w) {
		for (Province p : w.provinces) {
			if (w.realm(p.owner) == null || p.wild()) {
				continue;
			}
			for (Trouble t : of(p)) {
				boolean army = t.kind() == TroubleKind.BANDITS
						&& w.armiesAt(p.id).stream().anyMatch(a -> a.realm == p.owner);
				if (w.now() - t.since() < TroublesTuning.END_AFTER_MONTHS) {
					continue;
				}
				List<Realm> near = CompanyRoster.idleWithin(w, p.id, TroublesTuning.COMPANY_DAYS);
				double roll = w.dice.uniform(), chance = endChance(t.kind(), army);
				if (roll < chance) {
					end(w, p, t.kind(), army ? Event.Ending.ARMY : Event.Ending.FADED, World.NONE);
				} else if (roll < chance + TroublesTuning.COMPANY_END * near.size()) {
					endByCompany(w, p, t, near.getFirst());
				}
			}
		}
	}

	/**
	 * Monthly: in an owned province outside the deep wild, a roll to begin each kind it lacks, a
	 * twelfth of the year's chance by the season's share: beasts twice as likely in winter, bandits
	 * 1.5 times in autumn, the year's expected count unchanged. Then bandits and feuds add unrest,
	 * beasts devastation up to 40. A province left unowned loses its troubles, and one that changed
	 * owner its feud.
	 */
	public static void monthly(World w) {
		for (Province p : w.provinces) {
			Realm owner = w.realm(p.owner);
			for (TroubleKind kind : TroubleKind.values()) {
				if (owner != null && !p.wild() && of(p).stream().noneMatch(t -> t.kind() == kind) && w.dice
						.chance(chance(w, p, owner, kind) / WorldTuning.MONTHS_PER_YEAR * season(kind, w.season()))) {
					int severity = 1 + severity(w, p, owner, kind);
					list(p).add(new Trouble(kind, w.now(), severity));
					w.log(new Event.TroubleBegan(w.now(), p.id, kind, severity));
				}
			}
			for (Trouble t : of(p)) {
				if (p.owner == World.NONE || (t.kind() == TroubleKind.FEUD && p.ownerSince > t.since())) {
					end(w, p, t.kind(), Event.Ending.FADED, World.NONE);
				} else if (t.kind() == TroubleKind.BEASTS) {
					p.addDevastation(Math.clamp(TroublesTuning.BEASTS_DEVASTATION_CAP - p.devastation, 0,
							TroublesTuning.BEASTS_DEVASTATION * t.severity()));
				} else {
					Changes.unrest(w, p, TroublesTuning.UNREST * t.severity());
				}
			}
		}
	}

	/** The season's factor over the year's mean of them. */
	private static double season(TroubleKind kind, Season s) {
		double[] factors = TroublesTuning.SEASON[kind.ordinal()];
		return factors[s.ordinal()] / Arrays.stream(factors).average().orElseThrow();
	}

	/** Ends the province's trouble of that kind; {@code company} ended it, or NONE. */
	public static void end(World w, Province p, TroubleKind kind, Event.Ending by, int company) {
		list(p).removeIf(t -> t.kind() == kind);
		w.log(new Event.TroubleEnded(w.now(), p.id, kind, by, company));
	}

	/** The company is paid 40 gp a point of severity and one, as far as the owner can pay. */
	private static void endByCompany(World w, Province p, Trouble t, Realm company) {
		Realm owner = w.realm(p.owner);
		int bounty = Math.min(TroublesTuning.COMPANY_BOUNTY * (t.severity() + 1), Math.max(0, owner.treasury));
		owner.treasury -= bounty;
		company.treasury += bounty;
		end(w, p, t.kind(), Event.Ending.COMPANY, company.id);
	}

	private static double chance(World w, Province p, Realm owner, TroubleKind kind) {
		return switch (kind) {
		case BANDITS -> (TroublesTuning.BANDITS_BASE + (p.unrest + p.devastation) * TroublesTuning.BANDITS_PER_POINT
				+ (Relations.inWar(w, owner.id) ? TroublesTuning.BANDITS_AT_WAR : 0))
				* (p.fort > 0 ? TroublesTuning.FORT_FACTOR : 1);
		case BEASTS -> TroublesTuning.BEASTS_BASE + (wildNextDoor(w, p) ? TroublesTuning.BEASTS_WILD : 0)
				+ (lairNear(w, p) ? TroublesTuning.BEASTS_LAIR : 0);
		case FEUD -> (p.prosperity >= TroublesTuning.FEUD_PROSPERITY ? TroublesTuning.FEUD_BASE : 0)
				+ (Realms.wasUneasy(owner) || owner.regency ? TroublesTuning.FEUD_COURT : 0);
		};
	}

	/** The severity above 1. */
	private static int severity(World w, Province p, Realm owner, TroubleKind kind) {
		return switch (kind) {
		case BANDITS ->
			one(p.unrest >= TroublesTuning.BANDITS_GRAVE) + one(p.devastation >= TroublesTuning.BANDITS_GRAVE);
		case BEASTS -> one(wildNextDoor(w, p)) + one(lairNear(w, p));
		case FEUD -> one(p.prosperity >= TroublesTuning.FEUD_RICH) + one(owner.step <= TroublesTuning.FEUD_WEAK_STEP);
		};
	}

	private static double endChance(TroubleKind kind, boolean army) {
		return switch (kind) {
		case BANDITS -> army ? TroublesTuning.BANDITS_END_ARMY : TroublesTuning.BANDITS_END;
		case BEASTS -> TroublesTuning.BEASTS_END;
		case FEUD -> TroublesTuning.FEUD_END;
		};
	}

	private static boolean wildNextDoor(World w, Province p) {
		return Arrays.stream(p.neighbors).anyMatch(n -> w.provinces[n].wild());
	}

	private static boolean lairNear(World w, Province p) {
		return p.lair() != null || Arrays.stream(p.neighbors).anyMatch(n -> w.provinces[n].lair() != null);
	}

	private static int one(boolean holds) {
		return holds ? 1 : 0;
	}

	private static List<Trouble> list(Province p) {
		if (p.components.get(TROUBLES) == null) {
			p.components.set(TROUBLES, new ArrayList<>());
		}
		return p.components.get(TROUBLES);
	}
}
