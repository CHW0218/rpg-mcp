package lore.bridge;

import java.util.Set;
import lore.strategic.model.Realm;
import lore.strategic.model.Trait;
import lore.strategic.model.World;

/**
 * An office of a town, a hand for hire by its number in {@code person}, or a person of the world. A
 * merchant or a hand deals on their own account, not their town's owner's.
 */
record Holder(Locals.Role role, int person, int province) {
	static Holder of(Locals.Local l) {
		return new Holder(l.role(), l.role() == Locals.Role.SELLSWORD ? l.index() : World.NONE, l.province());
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
		return role == Locals.Role.SELLSWORD ? Locals.hands(w, w.provinces[province]).stream()
				.filter(h -> h.index() == person).findFirst().orElseThrow() : Locals.of(w, province, role.name());
	}
}
