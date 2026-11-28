package lore.bridge;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import lore.ground.Ground;
import lore.ground.Place;
import lore.strategic.model.Event;
import lore.strategic.model.Province;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import lore.strategic.report.Chronicle;

/** The trace a deed leaves in the world's chronicle (code design stage 4, section 5). */
final class Traces {
	private Traces() {
	}

	/** The deed in words, named by its province and that province's owner, or by its realm. */
	static Event.Deed of(World w, Deeds.Deed d) {
		String who = "A band led by " + d.who();
		Province p = switch (d.kind()) {
		case CLEAR_LAIR, STIR, SIEGE, SETTLE, CLAIM -> w.provinces[d.target()];
		case SLAY -> People.where(w, w.person(d.target())) == World.NONE ? null
				: w.provinces[People.where(w, w.person(d.target()))];
		case EMPTY_SITE -> w.provinces[site(w, d.target()).province()];
		case PAY, ROB, STANDING -> null;
		};
		Realm r = d.kind() == Deeds.Kind.CLAIM && d.realm() != World.NONE ? w.realm(d.realm())
				: p != null ? w.realm(p.owner)
						: d.kind() == Deeds.Kind.SLAY ? People.serving(w, w.person(d.target())) : w.realm(d.target());
		String text = switch (d.kind()) {
		case CLEAR_LAIR -> who + " cleared the lair in " + p.name + how(d);
		case SLAY -> d.reason() == null ? who + " slew " + w.person(d.target()).name + "."
				: w.person(d.target()).name + " " + d.reason() + ".";
		case PAY -> who + " paid " + d.amount() + " coin to " + r.name + ".";
		case ROB -> who + " robbed " + r.name + " of " + -d.amount() + " coin.";
		case CLAIM -> who + " was paid " + Math.abs(d.amount()) + " coin by " + d.reason() + ".";
		case STIR -> who + (d.amount() >= 0 ? " stirred up " : " calmed ") + p.name + ".";
		case SIEGE -> who + (d.amount() >= 0 ? " hastened the siege of " : " held back the siege of ") + p.name + ".";
		case EMPTY_SITE -> who + " emptied the " + site(w, d.target()).name() + how(d);
		case SETTLE -> who + switch (d.trouble()) {
		case BANDITS -> " made the roads of " + p.name + " safe";
		case BEASTS -> " hunted out the beasts of " + p.name;
		case FEUD -> " settled the feud in " + p.name;
		} + how(d);
		case STANDING -> throw new IllegalArgumentException("A standing deed leaves no trace.");
		};
		return new Event.Deed(w.month, d.day(), p == null ? World.NONE : p.id, r == null ? World.NONE : r.id,
				d.kind() == Deeds.Kind.EMPTY_SITE ? d.target() : World.NONE, text, d.kind() == Deeds.Kind.CLAIM);
	}

	/** How the work was done, as the game master judged it (code design stage 5a, section 2). */
	private static String how(Deeds.Deed d) {
		return d.reason() == null ? "." : " (" + d.reason() + ").";
	}

	/** The site the event made. */
	private static Place site(World w, int cause) {
		return Arrays.stream(w.provinces).flatMap(p -> Ground.places(w, p.id).stream()).filter(p -> p.cause() == cause)
				.findFirst().orElseThrow();
	}

	/** What changed, in the views' words. */
	static Map<String, Object> changed(World w, Deeds.Deed d, int firstEvent, Map<Integer, Integer> standing) {
		var m = new LinkedHashMap<String, Object>();
		m.put("deed", d.kind().name().toLowerCase());
		Province p = d.kind() == Deeds.Kind.CLEAR_LAIR || d.kind() == Deeds.Kind.STIR || d.kind() == Deeds.Kind.SIEGE
				? w.provinces[d.target()] : null;
		m.put("now", switch (d.kind()) {
		case CLEAR_LAIR -> (p.lair() == null ? "no lair" : "a lair: " + Places.strength(p.lair().tier()) + " of beasts")
				+ ", devastation " + WorldView.Scale.DEVASTATION.of(p.devastation);
		case PAY, ROB -> "treasury " + w.realm(d.target()).treasury;
		case STIR -> "unrest " + WorldView.Scale.UNREST.of(p.unrest);
		case SIEGE -> "besieged by " + w.realm(p.siege.besieger).name + ", month " + p.siege.months;
		case CLAIM -> d.realm() == World.NONE ? null : "treasury " + w.realm(d.realm()).treasury;
		case SLAY, EMPTY_SITE, STANDING, SETTLE -> null;
		});
		m.put("events", w.log.events().subList(firstEvent, w.log.size()).stream().filter(WorldView::shown)
				.map(e -> Chronicle.line(w, e)).toList());
		m.put("standing",
				d.realm() == World.NONE ? null : w.realm(d.realm()).name + ": " + standing.getOrDefault(d.realm(), 0));
		m.values().removeIf(v -> v == null);
		return m;
	}
}
