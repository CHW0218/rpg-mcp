package lore.strategic.people;

import lore.strategic.kernel.Module;
import lore.strategic.kernel.Phase;
import lore.strategic.kernel.Registry;
import lore.strategic.kernel.YearPhase;
import lore.strategic.model.Event;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.Site;
import lore.strategic.model.SiteKind;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Ambitions;
import lore.strategic.shared.Changes;
import lore.strategic.shared.Names;
import lore.strategic.shared.Realms;

/**
 * People in power, pretenders, the cohesion of realms, and their fall and crowning (spec 4 step 10,
 * 17.4; stage 1 spec step (b)).
 */
public final class PeopleModule implements Module {
	@Override
	public String name() {
		return "people";
	}

	@Override
	public void install(Registry r) {
		r.yearly(YearPhase.PEOPLE, Court::yearly);
		r.yearly(YearPhase.STABILITY, Cohesion::yearly);
		r.monthly(Phase.REALMS, Pretenders::monthly);
		r.monthly(Phase.REALMS, PeopleModule::deaths);
		r.on(Event.RealmFounded.class, (w, e) -> Succession.founded(w, w.realm(e.realm())));
		r.on(Event.HordeSettled.class, (w, e) -> Succession.founded(w, w.realm(e.realm())));
		r.monthly(Phase.REALMS, PeopleModule::crownCities);
	}

	/** Tick step 10: a KINGDOM or CITY that owns no province is destroyed. */
	public static void deaths(World w) {
		for (Realm r : w.landed()) {
			Realms.fixCapital(w, r);
			if (Realms.owned(w, r.id).isEmpty()) {
				fall(w, r);
			}
		}
	}

	private static void fall(World w, Realm r) {
		int years = (w.now() - r.foundedMonth) / WorldTuning.MONTHS_PER_YEAR;
		int event = w.log(new Event.RealmFell(w.now(), r.id, years));
		w.stats.landedDestroyed++;
		if (r.capital != World.NONE) {
			Site court = new Site(SiteKind.FALLEN_COURT, WorldTuning.FALLEN_COURT_TIER, w.now(), event, r.treasury);
			w.provinces[r.capital].addSite(court);
		}
		Changes.endRealm(w, r);
	}

	/**
	 * Tick step 10: a CITY that owns 4 or more provinces becomes a KINGDOM named for its capital.
	 */
	public static void crownCities(World w) {
		for (Realm r : w.living(RealmKind.CITY)) {
			if (Realms.owned(w, r.id).size() >= WorldTuning.CITY_CROWN_PROVINCES) {
				r.crown(Names.landed(RealmKind.KINGDOM, w.provinces[r.capital].name), w.now());
				r.ambition = Ambitions.choose(w, r);
				w.log(new Event.Crowned(w.now(), r.id));
			}
		}
	}
}
