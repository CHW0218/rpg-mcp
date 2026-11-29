package lore.bridge;

import java.util.ArrayList;
import java.util.List;
import lore.strategic.model.Event;
import lore.strategic.model.Realm;
import lore.strategic.model.World;
import se.hirt.mcp.rpg.persistence.Tx;

/**
 * What a free company and the band have between them (code design stage 10, sections 1 and 6): work
 * one did that the other was hired for or had taken, and wars they served on opposite sides. Read
 * from the events, the deeds and the work taken; nothing is stored.
 */
final class Rivals {
	private Rivals() {
	}

	static List<String> between(Tx tx, long cid, World w, Realm company) {
		List<Event> log = w.log.events();
		List<String> out = new ArrayList<>();
		Ledger ledger = WorldStore.ledger(tx, cid);
		for (Ledger.Done d : ledger.done) {
			String to = String.valueOf(d.deed().to());
			int p = to.startsWith(Noun.DEN) ? Integer.parseInt(to.split(":")[1]) : World.NONE;
			if (d.deed().band() && d.deed().kind() == Deeds.Kind.HARM && to.endsWith(":" + Noun.LAIR)
					&& log.stream().anyMatch(e -> e instanceof Event.Contract x && x.company() == company.id
							&& x.province() == p && x.month() <= d.deed().month())) {
				out.add(Dates.line(w, log.get(d.event())) + " " + company.name + " had been hired to clear it.");
			}
		}
		for (Promises.Work x : Promises.of(tx, cid)) {
			int p = x.id().place();
			if (x.open()) {
				log.reversed().stream()
						.filter(e -> (e instanceof Event.TroubleEnded || e instanceof Event.LairCleared)
								&& e.company() == company.id && e.province() == p)
						.findFirst().ifPresent(e -> out.add(Dates.line(w, e) + " The band had taken that work."));
			}
		}
		return out;
	}
}
