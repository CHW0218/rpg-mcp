package lore.strategic.diplomacy;

import lore.strategic.model.Event;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import lore.strategic.shared.Borders;
import lore.strategic.shared.Opinions;
import lore.strategic.shared.Persons;
import lore.strategic.shared.Relations;
import lore.strategic.shared.Strength;
import lore.strategic.shared.Wars;

/** Act 4 (spec 7.2): allying against a threat. */
final class Diplomacy {
	private Diplomacy() {
	}

	/**
	 * For the lowest-id threat that has a willing partner, allies with that partner with
	 * probability 0.3, x 2 under a trusting ruler; a suspicious one never does (design stage 9,
	 * 5.2).
	 */
	static boolean ally(World w, Realm r) {
		if (!Wars.canAlly(r)) {
			return false;
		}
		for (Realm threat : w.landed()) {
			if (!threatens(w, threat, r)) {
				continue;
			}
			Realm partner = partner(w, r, threat);
			if (partner == null) {
				continue;
			}
			if (!w.dice.chance(
					DiplomacyTuning.ALLY_CHANCE * DiplomacyTuning.ALLY_TEMPER[Persons.side(w, r, Trait.TRUSTING)])) {
				return false;
			}
			Wars.ally(w, r.id, partner.id);
			Persons.temper(w, r).forEach(t -> w.stats.alliancesUnder[t.ordinal()]++);
			w.log(new Event.Alliance(w.now(), r.id, partner.id));
			return true;
		}
		return false;
	}

	/**
	 * A KINGDOM within 2 steps of the border whose strength is above 0.8 x this realm's, and either
	 * its opinion of this realm is below -20 or this realm's opinion of it is below -30.
	 */
	private static boolean threatens(World w, Realm threat, Realm r) {
		return threat.kind == RealmKind.KINGDOM && threat.id != r.id
				&& Borders.within(w, r.id, threat.id, DiplomacyTuning.THREAT_RANGE)
				&& Strength.of(w, threat.id) > DiplomacyTuning.THREAT_STRENGTH_RATIO * Strength.of(w, r.id)
				&& (Opinions.of(w, threat.id, r.id) < DiplomacyTuning.THREAT_MAX_OPINION
						|| Opinions.of(w, r.id, threat.id) < DiplomacyTuning.THREAT_OWN_OPINION);
	}

	private static Realm partner(World w, Realm r, Realm threat) {
		for (Realm p : w.landed()) {
			boolean free = p.id != r.id && p.id != threat.id && !r.alliances.contains(p.id) && Wars.canAlly(p)
					&& !Relations.hostile(w, r.id, p.id);
			if (free && Opinions.of(w, p.id, r.id) >= DiplomacyTuning.PARTNER_MIN_OPINION
					&& (Borders.adjacent(w, p.id, threat.id) || p.people == r.people)) {
				return p;
			}
		}
		return null;
	}
}
