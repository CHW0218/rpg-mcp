package lore.bridge;

import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import lore.strategic.model.Army;
import lore.strategic.model.Event;
import lore.strategic.model.Person;
import lore.strategic.model.Realm;
import lore.strategic.model.RealmKind;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.character.RuntimeService;
import se.hirt.mcp.rpg.content.RulesData;
import se.hirt.mcp.rpg.ledger.LedgerService;
import se.hirt.mcp.rpg.persistence.Row;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.Json;
import se.hirt.mcp.rpg.protocol.Ref;
import se.hirt.mcp.rpg.protocol.RpgException;
import se.hirt.mcp.rpg.session.GameTime;

/**
 * Persons met as engine characters and realms as engine factions (code design stage 5a, sections 3
 * and 6).
 */
final class People {
	/** A stat block by office, from the installed SRD creatures. */
	private static final Map<String, String> STAT_BLOCK = Map.of("ruler", "srd5e:creature/noble", "general",
			"srd5e:creature/knight", "captain", "srd5e:creature/warrior-veteran", "kin", "srd5e:creature/noble");
	private static final String BY_RULE = "MECHANICAL_CONSEQUENCE";

	private People() {
	}

	/** meet: the person or office named, made a character once and bound, with their panel. */
	static Map<String, Object> meet(Kernel.Call c) {
		Bridge.Act a = c.a();
		Noun n = a.role() != null ? new Noun.Someone(who(c.tx(), c.cid(), c.w(), "to", a.to(), a.role(), a.place()))
				: c.to();
		n = n instanceof Noun.Site s ? Noun.den(c.w(), s.place()).orElse(n) : n;
		return switch (n) {
		case Noun.Someone s when s.who().local() != null ->
			Locals.meet(c.tx(), c.cid(), c.w(), c.rules(), s.who().local());
		case Noun.Someone s -> meet(c.tx(), c.cid(), c.w(), c.rules(), s.who().person());
		case Noun.Den d -> Foes.meet(c, d);
		default -> Kernel.nothing(n.name(c.w()) + " is not someone to meet: world:VIEW shows it");
		};
	}

	/** meet: the person's engine character, made once and bound, and the person's panel. */
	static Map<String, Object> meet(Tx tx, long cid, World w, RulesData rules, Person p) {
		Binds.Bind b = Binds.of(tx, cid, "person:" + p.id);
		String office = b != null ? b.state() : office(w, p);
		if (office == null) {
			throw RpgException.notAllowed(p.name + " holds no office in a living realm.");
		}
		var m = new LinkedHashMap<String, Object>();
		m.put("character", character(tx, cid, rules, Binds.Kind.PERSON, "person:" + p.id,
				STAT_BLOCK.get(office.substring(0, office.indexOf(' '))), p.name, office, p.age(w.month), where(w, p)));
		m.putAll(Panel.of(tx, cid, w, p, null, null));
		return m;
	}

	/**
	 * The engine character bound to {@code worldRef}, made once from the block at {@code where}.
	 */
	static String character(
		Tx tx, long cid, RulesData rules, Binds.Kind kind, String worldRef, String block, String name, String office,
		int age, int where) {
		Binds.Bind b = Binds.of(tx, cid, worldRef);
		if (b != null) {
			return b.engineRef();
		}
		long id = RuntimeService.insertCreature(tx, cid, rules.resolve("CREATURE", block).orElseThrow(), name, office,
				null, null, where == World.NONE ? null : WorldSync.end(WorldSync.bound(tx, cid), where), null);
		tx.update("character", id, Map.of("age", age));
		String character = Ref.of(Ref.CHARACTER, id);
		Binds.insert(tx, cid, kind, character, worldRef, office);
		return character;
	}

	/**
	 * A bound character died in the engine: the person dies in the world, by the party's hand if a
	 * party member did it or fought in the same encounter, else of the engine's cause.
	 */
	static void onDeath(Tx tx, long cid, long characterId, Long by, String cause) {
		Binds.Bind b = Binds.byEngine(tx, cid, Ref.of(Ref.CHARACTER, characterId));
		World w = b == null ? null : WorldStore.world(tx, cid);
		if (b != null && b.kind() == Binds.Kind.FOE) {
			Foes.onDeath(tx, cid, w, b, party(tx, cid, characterId, by));
		}
		Person p = b == null || b.kind() != Binds.Kind.PERSON ? null : w.person(Noun.id(b.worldRef()));
		if (p != null && p.alive) {
			boolean party = party(tx, cid, characterId, by);
			int first = w.log.size();
			Realm r = party ? serving(w, p) : null;
			WorldStore.act(tx, cid,
					Deeds.of(tx, cid, w, Deeds.Kind.HARM, party ? null : Deeds.FATE, Noun.PERSON + ":" + p.id, null, 0,
							0, r == null ? World.NONE : r.id, r == null ? 0 : Follow.wronged(w.person(r.ruler).temper),
							cause, party ? " slew " + p.name + "." : p.name + " " + cause + ".", Deeds.Seen.NAMED));
			WorldSync.months(tx, cid, w, first);
		}
	}

	/** Whether a party member did it, or fought in the same encounter. */
	private static boolean party(Tx tx, long cid, long characterId, Long by) {
		return by != null && RuntimeService.isPartyMember(tx, cid, by) || tx.query(
				"SELECT p.character_id FROM encounter_participant p JOIN encounter e ON e.id = p.encounter_id "
						+ "WHERE e.status IN ('RUNNING','WAITING_CHOICE') AND p.character_id <> ? AND p.encounter_id IN "
						+ "(SELECT encounter_id FROM encounter_participant WHERE character_id = ?)",
				characterId, characterId).stream()
				.anyMatch(r -> RuntimeService.isPartyMember(tx, cid, r.lng("character_id")));
	}

	/**
	 * After months have run: a bound person who died is dead in the engine, one whose office
	 * changed has a new description.
	 */
	static void months(Tx tx, long cid, World w, int firstEvent) {
		for (Binds.Bind b : Binds.all(tx, cid, Binds.Kind.PERSON)) {
			Person p = w.person(Integer.parseInt(b.worldRef().substring("person:".length())));
			Row c = tx.get("character", Ref.id(b.engineRef(), Ref.CHARACTER));
			String office = p.alive ? java.util.Objects.requireNonNullElse(office(w, p), "holds no office") : null;
			if (!p.alive && !"DEAD".equals(c.str("life_state"))) {
				String cause = w.log.events().subList(firstEvent, w.log.size()).stream().filter(e -> died(e, p.id))
						.map(e -> Dates.line(w, e)).reduce((a, z) -> z).orElse("died");
				tx.update("character", c.id(),
						Map.of("life_state", "DEAD", "current_hp", 0, "revision", c.lng("revision") + 1));
				LedgerService.append(tx, cid,
						new LedgerService.EventSpec("CHARACTER_DIED", p.name + " died (" + cause + ").",
								List.of(c.id()), "NOTABLE", "GM_ONLY", BY_RULE, null, c.lng("location_id"), null,
								Map.of()));
			} else if (p.alive && !office.equals(b.state())) {
				tx.update("character", c.id(), Map.of("description", office, "revision", c.lng("revision") + 1));
				Binds.state(tx, b, office);
			}
		}
	}

	/** Each living realm as a faction with its one-line state; rewritten when the line changes. */
	static void factions(Tx tx, long cid, World w) {
		Map<String, Binds.Bind> bound = new java.util.HashMap<>();
		Binds.all(tx, cid, Binds.Kind.REALM).forEach(b -> bound.put(b.worldRef(), b));
		Map<Integer, Integer> regard = Knowledge.regard(Knowledge.learned(tx, cid));
		for (Realm r : w.realms) {
			// The realm's regard for the band is the faction's standing toward the player (code design kernel, A0).
			String standing = Json.write(Map.of("player", regard.getOrDefault(r.id, 0)));
			String line = (r.alive ? WorldView.realmLine(w, r) : WorldView.realmName(r) + ", fallen") + " " + standing;
			Binds.Bind b = bound.get("realm:" + r.id);
			if (b == null && r.alive) {
				long seq = GameTime.currentSeq(tx, cid);
				long id = tx.insert("faction",
						Map.of("campaign_id", cid, "visibility", "GM_ONLY", "provenance", BY_RULE, "payload_json",
								Json.write(Map.of("state", line)), "created_at", Instant.now().toString(), "game_time",
								GameTime.render(seq), "game_seq", seq, "name", r.name, "standing_json", standing));
				Binds.insert(tx, cid, Binds.Kind.REALM, Ref.of("faction", id), "realm:" + r.id, line);
			} else if (b != null && !line.equals(b.state())) {
				Row f = tx.get("faction", Ref.id(b.engineRef(), "faction"));
				tx.update("faction", f.id(), Map.of("name", r.name, "payload_json", Json.write(Map.of("state", line)),
						"standing_json", standing, "revision", f.lng("revision") + 1));
				Binds.state(tx, b, line);
			}
		}
	}

	/** The event that tells of the person's death, by id; a kinsman's death leaves none. */
	static boolean died(Event e, int person) {
		return switch (e) {
		case Event.Succession s -> s.ruler() == person;
		case Event.Regency r -> r.ruler() == person;
		case Event.NewHouse n -> n.ruler() == person;
		case Event.LeaderKilled l -> l.person() == person;
		case Event.Usurped u -> u.killed() && u.old() == person;
		default -> false;
		};
	}

	/**
	 * "ruler of {realm}", "general of", "captain of" a company, "kin of"; null without an office.
	 */
	static String office(World w, Person p) {
		Realm r = serving(w, p);
		if (r == null) {
			return null;
		}
		String office = r.ruler == p.id ? (r.kind == RealmKind.COMPANY ? "captain" : "ruler")
				: r.generals.contains(p.id) ? "general" : "kin";
		return office + " of " + WorldView.realmName(r);
	}

	/** Where a person stands: with the army they lead, else at the capital of their realm. */
	static int where(World w, Person p) {
		Army led = w.armies.stream().filter(a -> a.leader == p.id).findFirst().orElse(null);
		Realm serves = serving(w, p);
		return led != null ? led.province : serves != null ? serves.capital : World.NONE;
	}

	/** The living realm the person rules, leads or serves as general or kin, or null. */
	static Realm serving(World w, Person p) {
		return w.living().stream().filter(r -> r.ruler == p.id || r.generals.contains(p.id) || r.kin.contains(p.id))
				.findFirst().orElse(null);
	}

	/** A local person, or else a person of the world. */
	record Who(Locals.Local local, Person person) {
		int place(World w) {
			return local != null ? local.province() : where(w, person);
		}

		String said(World w) {
			return local != null ? local.byname(w) + ", " + local.office(w) : person.name + ", " + office(w, person)
					+ " at " + (place(w) == World.NONE ? "no place" : w.provinces[place(w)].name);
		}
	}

	/**
	 * The person {@code role} (at {@code place} or the party's) or {@code who} names (code design
	 * stage 7, A1.1). A name: those at the party's place win over namesakes elsewhere; two or more
	 * there, or none there and two or more elsewhere, are refused naming each with office and
	 * place; none at all is refused under {@code param} with the nearest names.
	 */
	static Who who(Tx tx, long cid, World w, String param, String who, String role, String place) {
		String office = role != null ? role : Locals.role(who).isPresent() ? who : null;
		if (office != null) {
			return new Who(Locals.of(w, Locals.province(tx, cid, w, place), office), null);
		}
		if (who != null && who.matches("person:\\d+")) {
			return new Who(null, person(w, who));
		}
		int at = WorldSync.here(tx, cid);
		List<Who> named = named(w, who, 2);
		named = named.isEmpty() ? named(w, who, 1) : named;
		List<Who> here = named.stream().filter(n -> n.place(w) == at).toList();
		List<Who> pick = here.isEmpty() ? named : here;
		if (pick.size() > 1) {
			throw RpgException.invalidArgument(who + " names " + pick.size() + " people: "
					+ String.join("; ", pick.stream().map(n -> n.said(w)).toList())
					+ ". Name one by role and place, or person:N.");
		}
		return pick.stream().findFirst()
				.orElseThrow(
						() -> Refs
								.refused(param,
										"a name the views show, person:N, or role (" + Locals.ROLES + ") with place?",
										who,
										Stream.concat(
												Locals.all(w).stream()
														.sorted(Comparator
																.comparing((Locals.Local l) -> l.province() != at))
														.map(Locals.Local::name),
												w.persons.stream().filter(p -> p.alive).map(p -> p.name)).toList()));
	}

	/** The people a name answers to by {@code how} (Refs.match): locals, then the living. */
	private static List<Who> named(World w, String who, int how) {
		return Stream
				.concat(Locals.all(w).stream()
						.filter(l -> Refs.match(l.name(), who) == how || Refs.match(l.byname(w), who) == how)
						.map(l -> new Who(l, null)),
						w.persons.stream().filter(p -> p.alive && Refs.match(p.name, who) == how)
								.map(p -> new Who(null, p)))
				.toList();
	}

	/** The stat block of a person of the world, by office. */
	static String block(World w, Person p) {
		String office = office(w, p);
		return STAT_BLOCK.get(office == null ? "kin" : office.substring(0, office.indexOf(' ')));
	}

	/** By name or `person:{id}`; living; else refused with the nearest names. */
	static Person person(World w, String ref) {
		Person p = ref != null && ref.matches("person:\\d+")
				? w.person(Integer.parseInt(ref.substring("person:".length())))
				: w.persons.stream().filter(x -> x.alive && x.name.equalsIgnoreCase(ref)).findFirst().orElse(null);
		if (p == null || !p.alive) {
			throw Refs.refused("person", "a living person's name as the views show it, or person:N", ref,
					w.persons.stream().filter(x -> x.alive).map(x -> x.name).toList());
		}
		return p;
	}

	/**
	 * By its whole name, `realm:{id}`, or the start of a word of the name that only one living
	 * realm has (stage 7, A1.1): a fallen realm only by its whole name.
	 */
	static Optional<Realm> realm(World w, String ref) {
		if (ref != null && ref.matches("realm:\\d+")) {
			return Optional.ofNullable(w.realm(Integer.parseInt(ref.substring("realm:".length()))));
		}
		Optional<Realm> named = w.realms.stream().filter(r -> Refs.match(r.name, ref) == 2).findFirst();
		List<Realm> part = named.isPresent() ? List.of()
				: w.living().stream().filter(r -> Refs.match(r.name, ref) == 1).toList();
		return part.size() == 1 ? Optional.of(part.getFirst()) : named;
	}
}
