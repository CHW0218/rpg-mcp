package lore.strategic.diplomacy;

import lore.strategic.kernel.Ambitions;
import lore.strategic.kernel.Borders;
import lore.strategic.kernel.Effects;
import lore.strategic.kernel.GrantClaim;
import lore.strategic.kernel.Relations;
import lore.strategic.kernel.WorldTuning;
import lore.strategic.model.Cause;
import lore.strategic.model.Claim;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;

/** Yearly claims and ambitions (spec 11.6). */
final class Claims {
	private Claims() {
	}

	static void yearly(World w) {
		for (Realm r : w.living(RealmKind.KINGDOM)) {
			Person ruler = w.person(r.ruler);
			if (ruler.dip < DiplomacyTuning.CLAIM_MIN_DIP || Relations.atWar(w, r)) {
				continue;
			}
			Province target = target(w, r);
			if (target != null && w.dice.chance(DiplomacyTuning.CLAIM_CHANCE)) {
				int expires = w.now() + DiplomacyTuning.CLAIM_YEARS * WorldTuning.MONTHS_PER_YEAR;
				Effects.apply(w, new GrantClaim(r.id, target.id, new Claim(Cause.CLAIM, expires)));
				w.log(new Event.ClaimPressed(w.now(), r.id, target.id));
			}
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
