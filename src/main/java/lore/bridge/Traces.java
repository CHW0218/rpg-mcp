package lore.bridge;

import java.util.Arrays;
import lore.ground.Ground;
import lore.ground.Place;
import lore.strategic.model.Event;
import lore.strategic.model.World;

/** The trace a deed leaves in the world's chronicle (code design stage 4, section 5). */
final class Traces {
	private Traces() {
	}

	/** The deed in words, where it was done; a lie as it was said, a payment as a small thing. */
	static Event.Deed of(World w, Deeds.Deed d) {
		boolean said = d.kind() == Deeds.Kind.TELL || !d.band();
		int realm = d.realm() != World.NONE ? d.realm()
				: d.place() == World.NONE ? World.NONE : w.provinces[d.place()].owner;
		int site = d.kind() == Deeds.Kind.TAKE && d.to() != null && d.to().startsWith(Noun.SITE) ? Noun.id(d.to())
				: World.NONE;
		// Coin given to a realm is had at its court at once, as a payment made there.
		int at = d.kind() == Deeds.Kind.GIVE && d.coin() > 0 && d.realm() != World.NONE ? World.NONE
				// A town stirred up is where it happened, wherever the band stood.
				: d.kind() == Deeds.Kind.HARM && d.to().startsWith(Noun.TOWN + ":") ? Noun.id(d.to()) : d.place();
		return new Event.Deed(w.month, d.day(), at, realm, site, said ? d.text() : doer(d) + d.text(), !d.band());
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
		return d.seen() == Deeds.Seen.STRANGERS ? "Armed strangers" + rest
				: d.kind() == Deeds.Kind.HARM && d.to().startsWith(Noun.PERSON)
						? w.person(Noun.id(d.to())).name + " was found dead." : "Someone" + rest;
	}

	/** The deed's words without its doer and how it was done: " emptied the Vault of Dobamere". */
	static String done(Deeds.Deed d, Event.Deed e) {
		String text = e.text().substring(doer(d).length(), e.text().length() - 1);
		return d.how() != null && text.endsWith(" (" + d.how() + ")")
				? text.substring(0, text.length() - d.how().length() - 3) : text;
	}

	/**
	 * When others can first learn of it: at once if seen or a death in a town, else on the next
	 * month's first day.
	 */
	static long found(World w, Deeds.Deed d, Event.Deed e) {
		boolean town = d.kind() == Deeds.Kind.HARM && d.to().startsWith(Noun.PERSON) && e.province() != World.NONE
				&& !w.provinces[e.province()].wild();
		return d.seen() != Deeds.Seen.UNSEEN || town ? WorldStore.minute(d.month(), d.day())
				: WorldStore.minute(d.month() + 1, 0);
	}

	/** The site the event made. */
	static Place site(World w, int cause) {
		return Arrays.stream(w.provinces).flatMap(p -> Ground.places(w, p.id).stream()).filter(p -> p.cause() == cause)
				.findFirst().orElseThrow();
	}
}
