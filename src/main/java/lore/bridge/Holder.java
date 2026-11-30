package lore.bridge;

import java.util.Set;
import lore.strategic.model.Realm;
import lore.strategic.model.Trait;
import lore.strategic.model.World;

/**
 * An office of a town, a hand for hire or a feud's head by its number in {@code person}, or a
 * person of the world. A merchant or a hand deals on their own account, not their town's owner's.
 */
record Holder(Locals.Role role, int person, int province) {
	static Holder of(Locals.Local l) {
		return new Holder(l.role(), numbered(l.role()) ? l.index() : World.NONE, l.province());
	}

	/** Hands and the heads of a feud's houses are known by their number; an office by itself. */
	private static boolean numbered(Locals.Role role) {
		return role == Locals.Role.SELLSWORD || role == Locals.Role.HEAD;
	}

	String key(World w) {
		return role != null ? local(w).worldRef() : Noun.PERSON + ":" + person;
	}

	String words(World w) {
		return role != null ? local(w).byname(w) + ", " + local(w).office(w)
				: w.person(person).name + ", " + People.office(w, w.person(person));
	}

	Realm realm(World w) {
		return role == null ? People.serving(w, w.person(person))
				: role.ordinal() < Locals.Role.MERCHANT.ordinal() ? w.realm(w.provinces[province].owner) : null;
	}

	Set<Trait> temper(World w) {
		return role != null ? local(w).temper() : w.person(person).temper;
	}

	private Locals.Local local(World w) {
		return numbered(role) ? Locals.set(w, w.provinces[province]).stream()
				.filter(h -> h.role() == role && h.index() == person).findFirst().orElseThrow()
				: Locals.of(w, province, role.name());
	}
}
