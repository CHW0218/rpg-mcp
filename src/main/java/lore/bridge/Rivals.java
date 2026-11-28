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
		for (Ledger.Done d : WorldStore.ledger(tx, cid).done) {
			Deeds.Deed deed = d.deed();
			if (deed.kind() == Deeds.Kind.CLAIM && deed.want() != null
					&& Leads.Id.parse(deed.want()).end() == Wants.End.SERVICE) {
				int enemy = Integer.parseInt(Leads.Id.parse(deed.want()).tag().substring(1));
				log.stream()
						.filter(e -> e instanceof Event.Contract x
								&& x.company() == company.id && x.realm() == enemy && x.enemy() == deed.realm())
						.findFirst()
						.ifPresent(e -> out.add(Dates.month(w, deed.month()) + ": the band was paid for serving "
								+ w.realm(deed.realm()).name + " against " + w.realm(enemy).name + ", whom "
								+ company.name + " served."));
			}
			if (deed.kind() == Deeds.Kind.CLEAR_LAIR && log.stream().anyMatch(e -> e instanceof Event.Contract x
					&& x.company() == company.id && x.province() == deed.target() && x.month() <= deed.month())) {
				out.add(Dates.line(w, log.get(d.event())) + " " + company.name + " had been hired to clear it.");
			}
		}
		for (Binds.Bind b : Binds.all(tx, cid, Binds.Kind.WORK)) {
			int p = Leads.Id.parse(b.worldRef()).place();
			if (b.state().equals(Work.State.OVERTAKEN.name())) {
				log.reversed().stream()
						.filter(e -> (e instanceof Event.TroubleEnded || e instanceof Event.LairCleared)
								&& e.company() == company.id && e.province() == p)
						.findFirst().ifPresent(e -> out.add(Dates.line(w, e) + " The band had taken that work."));
			}
		}
		return out;
	}
}
