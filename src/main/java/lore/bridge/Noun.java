package lore.bridge;

import java.util.Optional;
import lore.ground.Place;
import lore.ground.PlaceKind;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.TroubleKind;
import lore.strategic.model.World;
import lore.strategic.troubles.Troubles;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Ref;

/**
 * Whom or what a deed is done to or with, by a name as the views give it (code design kernel, B3):
 * a person, a group, a den, a town, a site, a thing, or what is known.
 */
sealed interface Noun {
	int PHRASE = 5;
	String PERSON = "person", DEN = "den", LAIR = "lair", TOWN = "town", HOST = "host", SITE = "site", EVENT = "event:",
			LIE = "lie:";

	/** Its key in a deed's row. */
	String key();

	String name(World w);

	/** Where it is, or NONE. */
	int province(World w);

	/** A local or a person of the world. */
	record Someone(People.Who who) implements Noun {
		public String key() {
			return who.local() != null ? who.local().worldRef() : PERSON + ":" + who.person().id;
		}

		public String name(World w) {
			return who.said(w);
		}

		public int province(World w) {
			return who.place(w);
		}
	}

	/** A realm, a company or a horde: its court, and its host where it stands. */
	record Group(Realm realm) implements Noun {
		public String key() {
			return "realm:" + realm.id;
		}

		public String name(World w) {
			return WorldView.realmName(realm);
		}

		public int province(World w) {
			return realm.capital;
		}
	}

	/** A trouble's den, or with no trouble a lair. */
	record Den(int province, TroubleKind trouble) implements Noun {
		public String key() {
			return DEN + ":" + province + ":" + (trouble == null ? LAIR : trouble.name().toLowerCase());
		}

		public String name(World w) {
			Province p = w.provinces[province];
			return trouble == null ? "the lair in " + p.name : Troubles.of(p).stream().filter(t -> t.kind() == trouble)
					.findFirst().map(t -> Dens.of(w, p, t).foes() + " of " + p.name).orElse("the den in " + p.name);
		}

		public int province(World w) {
			return province;
		}
	}

	record Town(int province) implements Noun {
		public String key() {
			return TOWN + ":" + province;
		}

		public String name(World w) {
			return w.provinces[province].name;
		}

		public int province(World w) {
			return province;
		}
	}

	record Site(Place place) implements Noun {
		public String key() {
			return SITE + ":" + place.cause();
		}

		public String name(World w) {
			return "the " + place.name();
		}

		public int province(World w) {
			return place.province();
		}
	}

	record Item(Things.Thing thing) implements Noun {
		public String key() {
			return thing.id();
		}

		public String name(World w) {
			return thing.what();
		}

		public int province(World w) {
			return thing.province();
		}
	}

	/** An event the band knows, or a matter it does not ({@code event} NONE). */
	record Matter(int event, String line) implements Noun {
		public String key() {
			return event == World.NONE ? LIE + line : EVENT + event;
		}

		public String name(World w) {
			return line;
		}

		public int province(World w) {
			return World.NONE;
		}
	}

	/** The number at the end of a key. */
	static int id(String key) {
		return Integer.parseInt(key.substring(key.lastIndexOf(':') + 1));
	}

	/**
	 * By a want's id, a location ref, a thing's id, person:N, realm:N, a role here, or a name: a
	 * town's, a realm's, a house's or a person's, whole before the start of a word.
	 */
	static Noun of(Tx tx, long cid, World w, String ref) {
		Deeds.check(ref != null && !ref.isBlank(), "to", "Say to whom or what: a name the views show, or an id.");
		if (ref.matches("[a-z]+:p\\d+:.+")) {
			return of(tx, cid, w, Leads.Id.parse(ref));
		}
		if (ref.matches(Ref.LOCATION + ":\\d+")) {
			Place at = WorldSync.place(tx, cid, w, ref);
			return at.kind() == PlaceKind.TOWN ? new Town(at.province()) : new Site(at);
		}
		Optional<Things.Thing> thing = Things.of(tx, cid, w).stream().filter(t -> t.id().equalsIgnoreCase(ref))
				.findFirst();
		if (thing.isPresent()) {
			return new Item(thing.get());
		}
		int town = WorldSync.provinceNamed(w, ref);
		if (town != World.NONE) {
			return new Town(town);
		}
		Optional<Realm> realm = ref.matches("person:\\d+") ? Optional.empty() : People.realm(w, ref);
		if (realm.isPresent() && (Refs.match(realm.get().name, ref) == 2 || People.named(w, ref, 2).isEmpty())) {
			return new Group(realm.get());
		}
		// A phrase of five words or more is what is said, not a name: an event the band knows, or not.
		try {
			return new Someone(People.who(tx, cid, w, "to", ref, null, null));
		} catch (se.hirt.mcp.rpg.protocol.RpgException none) {
			// One the world has lost is still answered for, when no one living bears the name; a phrase
			// is what is said, not a name.
			var dead = w.persons.stream().filter(p -> !p.alive && Refs.match(p.name, ref) == 2).toList();
			if (dead.size() == 1 && People.named(w, ref, 2).isEmpty()) {
				return new Someone(new People.Who(null, dead.getFirst()));
			}
			if (ref.split(" ").length >= PHRASE) {
				return Work.known(tx, cid, ref);
			}
			throw none;
		}
	}

	/** The den, site or holder a want is about. */
	private static Noun of(Tx tx, long cid, World w, Leads.Id id) {
		return switch (id.end()) {
		case SETTLE -> new Den(id.place(), TroubleKind.valueOf(id.tag().toUpperCase()));
		case CLEAR -> new Den(id.place(), null);
		case DELVE -> new Site(Traces.site(w, Integer.parseInt(id.tag().substring(1))));
		case SIEGE -> Optional.ofNullable(w.provinces[id.place()].siege).<Noun> map(s -> new Group(w.realm(s.besieger)))
				.orElse(new Town(id.place()));
		default -> new Someone(id.holder().role() != null
				? new People.Who(Locals.of(w, id.holder().province(), id.holder().role().name()), null)
				: new People.Who(null, w.person(id.holder().person())));
		};
	}

	/** The trouble that dens at the site, if one does. */
	static Optional<Noun> den(World w, Place site) {
		Province p = w.provinces[site.province()];
		return Troubles.of(p).stream().filter(t -> site.equals(Dens.of(w, p, t).site())).findFirst()
				.map(t -> new Den(p.id, t.kind()));
	}
}
