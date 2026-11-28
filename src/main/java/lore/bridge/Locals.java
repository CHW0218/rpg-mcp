package lore.bridge;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lore.ground.Ground;
import lore.strategic.model.Dice;
import lore.strategic.model.Person;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.SeededDice;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Names;
import se.hirt.mcp.rpg.content.RulesData;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.protocol.RpgException;

/**
 * The holders of a town's offices, computed and not stored (code design stage 6, section 2): the
 * same answer every time, a new one when the town changes hands or a term of office ends.
 */
final class Locals {
	static final int TENURE_YEARS = 20, FIRST_AGE = 22, AGE_SPREAD = 30;
	static final List<String> MANNERS = List.of("blunt", "careful", "cheerful", "grasping", "proud", "suspicious",
			"weary", "warm");

	/** An office and the stat block of the engine character made for its holder. */
	enum Role {
		REEVE("noble"),
		INNKEEPER("commoner"),
		CAPTAIN("guard-captain"),
		SMITH("commoner"),
		PRIEST("priest-acolyte"),
		ELDER("commoner"),
		HEALER("priest-acolyte");

		final String block;

		Role(String block) {
			this.block = "srd5e:creature/" + block;
		}
	}

	/** The holder of an office since {@code since}, of the people {@code people}. */
	record Local(Role role, int province, int since, String name, int age, int people, String manner) {
		/** A reeve in a capital is its steward. */
		String office(World w) {
			Province p = w.provinces[province];
			Realm owner = w.realm(p.owner);
			boolean steward = role == Role.REEVE && owner != null && owner.capital == province;
			return (steward ? "steward" : role.name().toLowerCase()) + " of " + p.name;
		}

		String worldRef() {
			return "local:p" + province + ":" + role.name().toLowerCase() + ":" + since;
		}
	}

	private Locals() {
	}

	/** The role by name ("steward" is the reeve's office in a capital), or empty. */
	static Optional<Role> role(String name) {
		String n = "steward".equalsIgnoreCase(name) ? Role.REEVE.name() : name;
		return Arrays.stream(Role.values()).filter(r -> r.name().equalsIgnoreCase(n)).findFirst();
	}

	/**
	 * The present holder: drawn from its own dice, seeded by the world's seed, the province, the
	 * role, the month its owner took it and the term of office within that; the world's dice are
	 * not touched.
	 */
	static Local of(World w, int province, String roleName) {
		Role role = role(roleName).orElseThrow(() -> RpgException.invalidArgument("role must be one of "
				+ String.join(", ", Arrays.stream(Role.values()).map(r -> r.name().toLowerCase()).toList()) + "."));
		Province p = w.provinces[province];
		Deeds.check(!p.wild(), "place", p.name + " is deep wild: no one holds an office there.");
		Deeds.check(
				role != Role.CAPTAIN || p.fort > 0
						|| Ground.bands(w, province).stream().anyMatch(b -> b.realm() == p.owner),
				"role", p.name + " has no fort or garrison, so no captain.");
		int took = Math.max(p.ownerSince, 0), tenure = TENURE_YEARS * WorldTuning.MONTHS_PER_YEAR;
		int since = took + (w.month - took) / tenure * tenure;
		Dice dice = new SeededDice(Objects.hash(w.seed, province, role.ordinal(), took, since));
		String name = Names.person(dice, p.majority());
		int age = FIRST_AGE + dice.d(AGE_SPREAD) - 1 + (w.month - since) / WorldTuning.MONTHS_PER_YEAR;
		return new Local(role, province, since, name, age, p.majority(), dice.pick(MANNERS));
	}

	/** who: the holder in the views' words. */
	static Map<String, Object> who(World w, Local l) {
		var m = new LinkedHashMap<String, Object>();
		m.put("name", l.name());
		m.put("age", l.age());
		m.put("people", Names.people(l.people()));
		m.put("office", l.office(w));
		m.put("manner", l.manner());
		m.put("answers_to", answersTo(w, l));
		m.put("in_office", (w.month - l.since()) / WorldTuning.MONTHS_PER_YEAR + " years");
		return m;
	}

	/** meet {role}: the holder's engine character, made once and bound, and the holder's panel. */
	static Map<String, Object> meet(Tx tx, long cid, World w, RulesData rules, Local l) {
		var m = new LinkedHashMap<String, Object>();
		m.put("character", People.character(tx, cid, rules, Binds.Kind.LOCAL, l.worldRef(), l.role().block, l.name(),
				l.office(w), l.age(), l.province()));
		m.putAll(Panel.of(tx, cid, w, l));
		return m;
	}

	/** The province named by {@code place}, or the party's. */
	static int province(Tx tx, long cid, World w, String place) {
		return place == null ? WorldSync.require(WorldSync.here(tx, cid), "The party's province")
				: WorldSync.province(tx, cid, w, place);
	}

	/** The reeve and the captain answer to the owner's ruler, the others to the reeve. */
	private static String answersTo(World w, Local l) {
		if (l.role() != Role.REEVE && l.role() != Role.CAPTAIN) {
			Local reeve = of(w, l.province(), Role.REEVE.name());
			return reeve.name() + ", " + reeve.office(w);
		}
		Realm owner = w.realm(w.provinces[l.province()].owner);
		Person ruler = owner == null ? null : w.person(owner.ruler);
		return ruler == null ? "no one" : ruler.name + ", " + People.office(w, ruler);
	}
}
