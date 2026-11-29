package lore.bridge;

import java.util.Comparator;
import lore.strategic.model.Event;
import lore.strategic.model.World;

/**
 * What people call the band where it stands (code design stage 10, section 3): "the band that" and
 * its gravest deed known there by the company's name, or "strangers". Read from the deeds and what
 * has reached the place, the same on every call.
 */
final class Name {
	static final String STRANGERS = "strangers";

	private Name() {
	}

	static String of(Knowledge k) {
		return k.ledger().done.stream()
				.filter(d -> d.event() != World.NONE && d.deed().band() && d.deed().seen() == Deeds.Seen.NAMED
						&& gravity(d.deed()) >= 0 && k.has(d.event()))
				.min(Comparator.comparingInt(d -> gravity(d.deed())))
				.map(d -> "the band that" + Traces.done(d.deed(), (Event.Deed) k.w().log.events().get(d.event())))
				.orElse(STRANGERS);
	}

	/**
	 * Gravest first: a life, a siege, a thing brought home, a site emptied, a den ended, a treasury
	 * robbed, a town stirred, coin given; else it gives no name.
	 */
	private static int gravity(Deeds.Deed d) {
		String to = d.to() == null ? "" : d.to().split(":")[0];
		return switch (d.kind()) {
		case HARM -> switch (to) {
		case Noun.PERSON -> 0;
		case "realm" -> 1;
		case Noun.DEN -> 4;
		case Noun.TOWN -> 6;
		default -> -1;
		};
		case GIVE -> d.what() != null && d.standing() > 0 ? 2 : d.coin() > 0 && d.realm() != World.NONE ? 7 : -1;
		case TAKE -> to.equals(Noun.SITE) && d.what() == null ? 3 : d.coin() > 0 ? 5 : -1;
		default -> -1;
		};
	}

	/**
	 * Distinct pieces of work of the kind the band is known for by name where {@code k} stands: a
	 * den ended by its deed; wages and word, which no deed of the band's ends, by their pay.
	 */
	static long known(Knowledge k, Wants.Kind kind) {
		return k.ledger().done.stream().filter(x -> x.event() != World.NONE && k.has(x.event())).map(Ledger.Done::deed)
				.filter(d -> Promises.want(d.what()) && Leads.Id.parse(d.what()).kind() == kind
						&& (d.band() ? d.kind() == Deeds.Kind.HARM && d.seen() == Deeds.Seen.NAMED
								: d.kind() == Deeds.Kind.GIVE && (Leads.Id.parse(d.what()).end().daily()
										|| Leads.Id.parse(d.what()).end() == Wants.End.TELL)))
				.map(Deeds.Deed::what).distinct().count();
	}
}
