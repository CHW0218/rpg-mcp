package lore.strategic.diplomacy;

import lore.strategic.model.Cause;
import lore.strategic.model.Claim;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Ambitions;
import lore.strategic.shared.Borders;
import lore.strategic.shared.Persons;
import lore.strategic.shared.Relations;

/** Yearly claims and ambitions (spec 11.6). */
public final class Claims {
	private Claims() {
	}

	/** A restless ruler presses claims at x 2, a content one none (design stage 9, 5.2). */
	public static void yearly(World w) {
		for (Realm r : w.living(RealmKind.KINGDOM)) {
			Person ruler = w.person(r.ruler);
			if (ruler.dip < DiplomacyTuning.CLAIM_MIN_DIP || Relations.atWar(w, r)) {
				continue;
			}
			Province target = target(w, r);
			double chance = DiplomacyTuning.CLAIM_CHANCE
					* DiplomacyTuning.CLAIM_TEMPER[Persons.side(w, r, Trait.RESTLESS)];
			if (target != null && w.dice.chance(chance)) {
				int expires = w.now() + DiplomacyTuning.CLAIM_YEARS * WorldTuning.MONTHS_PER_YEAR;
				r.claims.put(target.id, new Claim(Cause.CLAIM, expires));
				w.log(new Event.ClaimPressed(w.now(), r.id, target.id));
			}
		}
		for (Province p : w.provinces) {
			int lost = w.now() - p.ownerSince;
			p.cores.removeIf(c -> c != p.owner
					&& lost >= DiplomacyTuning.CORE_MONTHS[w.realm(c).people == p.majority() ? 1 : 0]);
		}
		Ambitions.chooseAll(w);
	}

	/**
	 * An adjacent province of another KINGDOM or CITY: lowest fort, then highest prosperity, then
	 * lowest id.
	 */
	private static Province target(World w, Realm r) {
		Province best = null;
		for (Province p : w.provinces) {
			Realm owner = w.realm(p.owner);
			if (owner == null || owner.id == r.id || !owner.kind.landed() || !Borders.adjacentTo(w, r.id, p.id)) {
				continue;
			}
			if (best == null || p.fort < best.fort || (p.fort == best.fort && p.prosperity > best.prosperity)) {
				best = p;
			}
		}
		return best;
	}
}
