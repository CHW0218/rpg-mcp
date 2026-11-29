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

/** The trace a deed leaves in the world's chronicle (code design stage 4, section 5). */
final class Traces {
	private Traces() {
	}

	/** The deed in words, named by its province and that province's owner, or by its realm. */
	static Event.Deed of(World w, Deeds.Deed d) {
		String who = doer(d);
		Province p = switch (d.kind()) {
		case CLEAR_LAIR, STIR, SIEGE, SETTLE, CLAIM, BROUGHT -> w.provinces[d.target()];
		case SLAY -> People.where(w, w.person(d.target())) == World.NONE ? null
				: w.provinces[People.where(w, w.person(d.target()))];
		case EMPTY_SITE -> w.provinces[site(w, d.target()).province()];
		case PAY, ROB, STANDING, TELL, ASKED, AGREED, SOLD -> null;
		};
		Realm r = (d.kind() == Deeds.Kind.CLAIM || d.kind() == Deeds.Kind.BROUGHT) && d.realm() != World.NONE
				? w.realm(d.realm()) : p != null ? w.realm(p.owner)
						: d.kind() == Deeds.Kind.SLAY ? People.serving(w, w.person(d.target())) : w.realm(d.target());
		String text = switch (d.kind()) {
		case CLEAR_LAIR -> who + " cleared the lair in " + p.name + how(d);
		case SLAY -> d.reason() == null ? who + " slew " + w.person(d.target()).name + "."
				: w.person(d.target()).name + " " + d.reason() + ".";
		case PAY -> who + " paid " + d.amount() + " gp to " + r.name + ".";
		case ROB -> who + " robbed " + r.name + " of " + -d.amount() + " gp.";
		case CLAIM -> who + " was paid " + Math.abs(d.amount()) + " gp by " + d.reason() + ".";
		case STIR -> who + (d.amount() >= 0 ? " stirred up " : " calmed ") + p.name + ".";
		case SIEGE -> who + (d.amount() >= 0 ? " hastened the siege of " : " held back the siege of ") + p.name + ".";
		case EMPTY_SITE -> who + " emptied the " + site(w, d.target()).name() + how(d);
		case SETTLE -> who + switch (d.trouble()) {
		case BANDITS -> " made the roads of " + p.name + " safe";
		case BEASTS -> " hunted out the beasts of " + p.name;
		case FEUD -> " settled the feud in " + p.name;
		} + how(d);
		case BROUGHT -> who + " brought " + d.reason() + ".";
		case STANDING, TELL, ASKED, AGREED, SOLD -> throw new IllegalArgumentException(d.kind() + " leaves no trace.");
		};
		return new Event.Deed(w.month, d.day(), p == null ? World.NONE : p.id, r == null ? World.NONE : r.id,
				d.kind() == Deeds.Kind.EMPTY_SITE ? d.target() : World.NONE, text, d.kind() == Deeds.Kind.CLAIM);
	}

	private static String doer(Deeds.Deed d) {
		return "A band led by " + d.who();
	}

	/**
	 * What others can know of a deed (code design stage 8, section 5): the doer if seen and named,
	 * "armed strangers" if seen, else only what is found.
	 */
	static String told(World w, Deeds.Deed d, Event.Deed e) {
		if (d.seen() == Deeds.Seen.NAMED || !e.text().startsWith(doer(d))) {
			return e.text();
		}
		String rest = e.text().substring(doer(d).length());
		return d.seen() == Deeds.Seen.STRANGERS ? "Armed strangers" + rest : switch (d.kind()) {
		case SLAY -> w.person(d.target()).name + " was found dead.";
		case ROB -> "The treasury of " + w.realm(d.target()).name + " was robbed of " + -d.amount() + " gp.";
		default -> "Someone" + rest;
		};
	}

	/** The deed's words without its doer and how it was done: " emptied the Vault of Dobamere". */
	static String done(Deeds.Deed d, Event.Deed e) {
		String text = e.text().substring(doer(d).length(), e.text().length() - 1);
		return text.endsWith(" (" + d.reason() + ")") ? text.substring(0, text.length() - d.reason().length() - 3)
				: text;
	}

	/**
	 * When others can first learn of it: at once if seen or a death in a town, else on the next
	 * month's first day.
	 */
	static long found(World w, Deeds.Deed d, Event.Deed e) {
		boolean town = d.kind() == Deeds.Kind.SLAY && e.province() != World.NONE && !w.provinces[e.province()].wild();
		return d.seen() != Deeds.Seen.UNSEEN || town ? WorldStore.minute(d.month(), d.day())
				: WorldStore.minute(d.month() + 1, 0);
	}

	/** How the work was done, as the game master judged it (code design stage 5a, section 2). */
	private static String how(Deeds.Deed d) {
		return d.reason() == null ? "." : " (" + d.reason() + ").";
	}

	/** The site the event made. */
	static Place site(World w, int cause) {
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
				+ ", devastation " + WorldView.Scale.DEVASTATION.word(p.devastation);
		// A treasury's number is closed to the party (stage 8 review): what moved, and the treasury in words.
		case PAY, ROB -> (d.amount() >= 0 ? "paid " : "took ") + Math.abs(d.amount()) + " gp; "
				+ Far.words(w.realm(d.target())).getFirst();
		case STIR -> "unrest " + WorldView.Scale.UNREST.word(p.unrest);
		case SIEGE -> "besieged by " + w.realm(p.siege.besieger).name + ", month " + p.siege.months;
		case CLAIM -> d.realm() == World.NONE ? null
				: "was paid " + -d.amount() + " gp; " + Far.words(w.realm(d.realm())).getFirst();
		case TELL -> "told: " + Dates.line(w, w.log.events().get(d.target()));
		case SLAY, EMPTY_SITE, STANDING, SETTLE, ASKED, AGREED, SOLD, BROUGHT -> null;
		});
		m.put("events", w.log.events().subList(firstEvent, w.log.size()).stream().filter(WorldView::shown)
				.map(e -> Dates.line(w, e)).toList());
		m.put("standing",
				d.realm() == World.NONE ? null : w.realm(d.realm()).name + ": " + standing.getOrDefault(d.realm(), 0));
		m.values().removeIf(v -> v == null);
		return m;
	}
}
