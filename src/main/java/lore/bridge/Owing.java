package lore.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lore.strategic.model.Realm;
import lore.strategic.model.Trait;
import lore.strategic.model.World;
import lore.strategic.model.WorldTuning;
import lore.strategic.shared.Relations;
import se.hirt.mcp.rpg.persistence.Tx;
import se.hirt.mcp.rpg.session.Calendar;
import se.hirt.mcp.rpg.session.GameTime;

/**
 * What the band and the holders of wants owe each other and have agreed (code design wants, section
 * 4): read from the deeds, shown in `now.open` and as the holders' wants.
 */
final class Owing {
	static final int BROKEN = 10, BROKEN_WRATHFUL = 15, BROKEN_PATIENT = 5, SEASON_MONTHS = 3;
	private static final List<String> SEASONS = List.of("winter", "spring", "summer", "autumn");

	private Owing() {
	}

	/** What the payers still owe the band for work reported and short paid, as wants of theirs. */
	static List<Wants.Want> debts(Tx tx, long cid, World w) {
		List<Wants.Want> out = new ArrayList<>();
		for (Binds.Bind b : Binds.all(tx, cid, Binds.Kind.WORK)) {
			String id = b.worldRef();
			List<Deeds.Deed> deeds = Binds.deeds(tx, cid, b);
			long claims = deeds.stream().filter(d -> d.kind() == Deeds.Kind.CLAIM && id.equals(d.want())).count();
			boolean advanced = deeds.stream().anyMatch(d -> d.kind() == Deeds.Kind.AGREED && id.equals(d.want())
					&& Bargain.Term.ADVANCE.name().equalsIgnoreCase(d.reason()));
			if (b.state().equals(Work.State.RESOLVED.name()) && claims > (advanced ? 1 : 0)) {
				Work.Owed o = Work.owed(tx, cid, w, b, Leads.Id.parse(id), deeds);
				int due = o.coin() - Bargain.paid(deeds, id);
				out.add(debt(w, Leads.Id.parse(id), Leads.Id.parse(id).kind(),
						"Owes the band " + due + " gp for work reported.", o.payer(), o.words(), due));
			} else if (b.state().equals(Work.State.OWED.name())) {
				out.add(owing(w, deeds, Leads.Id.parse(id)));
			}
		}
		return out;
	}

	/** A sum owed between a holder and the band, as a want of the holder (section 4). */
	static Wants.Want debt(World w, Leads.Id id, Wants.Kind kind, String cause, Realm payer, String from, int due) {
		return new Wants.Want(id.toString(), kind, Wants.End.CLAIM, id.holder(), 2, w.provinces[id.place()].name, cause,
				id.province(), due, payer, from, "it is remembered", List.of());
	}

	/** The holder's want of an advance back, for work the band dropped. */
	static Wants.Want owing(World w, List<Deeds.Deed> deeds, Leads.Id id) {
		int gp = Bargain.paid(deeds, id.toString());
		Realm r = advancer(w, deeds, id);
		return debt(w, id, Wants.Kind.GAIN, "The band owes back " + gp + " gp advanced for work it dropped.", r,
				r == null ? null : r.name, gp);
	}

	/**
	 * Work dropped with an advance unpaid back: the holder's realm thinks the less of the band by
	 * the holder's nature.
	 */
	static void broken(Tx tx, long cid, World w, Binds.Bind b) {
		Leads.Id id = Leads.Id.parse(b.worldRef());
		Realm r = advancer(w, Binds.deeds(tx, cid, b), id);
		List<String> rules = Nature.rules(id.holder().temper(w));
		int cost = rules.contains(Nature.rule(Trait.WRATHFUL)) ? BROKEN_WRATHFUL
				: rules.contains(Nature.rule(Trait.PATIENT)) ? BROKEN_PATIENT : BROKEN;
		if (r != null) {
			WorldStore.act(tx, cid, Deeds.made(tx, cid, w, Deeds.Kind.STANDING, r.id, 0, r.id, -cost,
					"an advance taken and the work dropped", null).on(b.worldRef()), b.id());
		}
	}

	/** claim on work dropped after an advance: the band pays it back where its holder is. */
	static Map<String, Object> repay(Tx tx, long cid, World w, int here, Binds.Bind b) {
		Leads.Id id = Leads.Id.parse(b.worldRef());
		List<Deeds.Deed> deeds = Binds.deeds(tx, cid, b);
		int gp = Bargain.paid(deeds, id.toString());
		Realm r = advancer(w, deeds, id);
		Deeds.check(here == id.province() && r != null, "lead",
				"Pay it back to " + id.holder().words(w) + " at " + w.provinces[id.province()].name + ".");
		Work.credit(tx, cid, -gp, r.name);
		Deeds.Deed d = Deeds.made(tx, cid, w, Deeds.Kind.PAY, r.id, gp, r.id, 0, null, null).on(id.toString());
		int first = w.log.size();
		WorldStore.act(tx, cid, d, b.id());
		WorldSync.months(tx, cid, w, first);
		Binds.state(tx, b, Work.State.DONE.name());
		Map<String, Object> m = Traces.changed(w, d, first, Knowledge.regard(Knowledge.learned(tx, cid)));
		m.put("repaid", Map.of("gp", gp, "to", r.name));
		return m;
	}

	/**
	 * The terms agreed that still bind (section 4): a retainer for its weeks, leave to the end of
	 * its season, service while the realm's war lasts. An advance stands with its work.
	 */
	static List<String> held(Tx tx, long cid, World w) {
		Calendar calendar = Calendar.forCampaign(tx, cid);
		long now = GameTime.currentSeq(tx, cid);
		List<String> out = new ArrayList<>();
		for (Deeds.Deed d : Deeds.rows(tx, cid)) {
			Realm r = w.realm(d.realm());
			long until = WorldStore.minute(d.month(), d.day())
					+ (long) d.amount() * Bargain.DAYS_A_WEEK * WorldStore.MINUTES_PER_DAY;
			int season = Math.floorMod(d.month() + 1, WorldTuning.MONTHS_PER_YEAR) / SEASON_MONTHS;
			String line = d.kind() != Deeds.Kind.AGREED || r == null ? null
					: switch (Bargain.Term.valueOf(d.reason().toUpperCase())) {
					case RETAINER -> now >= until ? null
							: Leads.Id.parse(d.want()).holder().words(w) + " keeps the band on the "
									+ Leads.Id.parse(d.want()).end().name().toLowerCase() + " of "
									+ w.provinces[d.target()].name + " until " + calendar.dateOf(until).get("display")
									+ ", whether or not it is needed";
					case LEAVE -> w.month - d.month() > SEASON_MONTHS - 1 - Math.floorMod(d.month() + 1, SEASON_MONTHS)
							? null : "the band has leave to pass through " + r.name + " until the end of "
									+ SEASONS.get(season);
					case SERVICE ->
						Relations.inWar(w, r.id) ? "the band serves " + r.name + " in its war, until it ends" : null;
					case ADVANCE, RATE -> null;
					};
			if (line != null) {
				out.add(line);
			}
		}
		return out;
	}

	/** The realm that paid the advance, or the holder's town's owner where the town did. */
	private static Realm advancer(World w, List<Deeds.Deed> deeds, Leads.Id id) {
		return deeds.stream()
				.filter(d -> d.kind() == Deeds.Kind.CLAIM && id.toString().equals(d.want()) && d.realm() != World.NONE)
				.findFirst().map(d -> w.realm(d.realm())).orElse(w.realm(w.provinces[id.province()].owner));
	}
}
