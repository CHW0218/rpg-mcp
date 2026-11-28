package lore.bridge;

import java.util.Arrays;
import lore.ground.Ground;
import lore.ground.Place;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;

/** The trace a deed leaves in the world's chronicle (code design stage 4, section 5). */
final class Traces {
	private Traces() {
	}

	/** The deed in words, named by its province and that province's owner, or by its realm. */
	static Event.Deed of(World w, Deeds.Deed d) {
		String who = "A band led by " + d.who();
		Province p = switch (d.kind()) {
		case CLEAR_LAIR, STIR, SIEGE, SETTLE -> w.provinces[d.target()];
		case SLAY -> Deeds.where(w, w.person(d.target())) == World.NONE ? null
				: w.provinces[Deeds.where(w, w.person(d.target()))];
		case EMPTY_SITE -> w.provinces[site(w, d.target()).province()];
		case PAY, ROB, WAGE, STANDING -> null;
		};
		Realm r = p != null ? w.realm(p.owner)
				: d.kind() == Deeds.Kind.SLAY ? Deeds.serving(w, w.person(d.target())) : w.realm(d.target());
		String text = switch (d.kind()) {
		case CLEAR_LAIR -> who + " cleared the lair in " + p.name + ".";
		case SLAY -> who + " slew " + w.person(d.target()).name + ".";
		case PAY -> who + " paid " + d.amount() + " coin to " + r.name + ".";
		case ROB -> who + " robbed " + r.name + " of " + -d.amount() + " coin.";
		case WAGE -> who + " served " + r.name + " for " + -d.amount() + " coin"
				+ (d.reason() == null ? "" : ": " + d.reason()) + ".";
		case STIR -> who + (d.amount() >= 0 ? " stirred up " : " calmed ") + p.name + ".";
		case SIEGE -> who + (d.amount() >= 0 ? " hastened the siege of " : " held back the siege of ") + p.name + ".";
		case EMPTY_SITE -> who + " emptied the " + site(w, d.target()).name() + ".";
		case SETTLE -> who + switch (d.trouble()) {
		case BANDITS -> " made the roads of " + p.name + " safe.";
		case BEASTS -> " hunted out the beasts of " + p.name + ".";
		case FEUD ->
			" settled the feud in " + p.name + (d.reason() == null ? "." : ", siding with " + d.reason() + ".");
		};
		case STANDING -> throw new IllegalArgumentException("A standing deed leaves no trace.");
		};
		return new Event.Deed(w.month, d.day(), p == null ? World.NONE : p.id, r == null ? World.NONE : r.id,
				d.kind() == Deeds.Kind.EMPTY_SITE ? d.target() : World.NONE, text);
	}

	/** The site the event made. */
	private static Place site(World w, int cause) {
		return Arrays.stream(w.provinces).flatMap(p -> Ground.places(w, p.id).stream()).filter(p -> p.cause() == cause)
				.findFirst().orElseThrow();
	}
}
