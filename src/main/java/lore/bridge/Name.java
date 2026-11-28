package lore.bridge;

import java.util.Comparator;
import java.util.List;
import lore.strategic.model.Event;
import lore.strategic.model.World;

/**
 * What people call the band where it stands (code design stage 10, section 3): "the band that" and
 * its gravest deed known there by the company's name, or "strangers". Read from the deeds and what
 * has reached the place, the same on every call.
 */
final class Name {
	static final String STRANGERS = "strangers";
	/** The deeds that give the band a name, gravest first. */
	private static final List<Deeds.Kind> GRAVITY = List.of(Deeds.Kind.SLAY, Deeds.Kind.SIEGE, Deeds.Kind.BROUGHT,
			Deeds.Kind.EMPTY_SITE, Deeds.Kind.CLEAR_LAIR, Deeds.Kind.SETTLE, Deeds.Kind.ROB, Deeds.Kind.STIR,
			Deeds.Kind.PAY);

	private Name() {
	}

	static String of(Knowledge k) {
		return k.ledger().done.stream()
				.filter(d -> d.event() != World.NONE && d.deed().seen() == Deeds.Seen.NAMED
						&& GRAVITY.contains(d.deed().kind()) && k.has(d.event()))
				.min(Comparator.comparingInt(d -> GRAVITY.indexOf(d.deed().kind())))
				.map(d -> "the band that" + Traces.done(d.deed(), (Event.Deed) k.w().log.events().get(d.event())))
				.orElse(STRANGERS);
	}
}
