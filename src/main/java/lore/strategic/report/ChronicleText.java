package lore.strategic.report;

import java.util.List;
import lore.strategic.model.Age;
import lore.strategic.model.Event;
import lore.strategic.model.Power;
import lore.strategic.model.PowerEvents;
import lore.strategic.model.World;
import lore.strategic.shared.Names;

/** The chronicle's templates, verbatim from spec 12 and 16 and stage 1 spec b.10 and c.5. */
public final class ChronicleText {
	private final World w;
	/** The month of the event being rendered; realms are named as they were then. */
	private final int month;

	private ChronicleText(World w, int month) {
		this.w = w;
		this.month = month;
	}

	/** The sentence, led by the event's name where it has one (code design sight, section 2). */
	public static String of(World w, Event e) {
		String name = Titles.of(w, e);
		return (name.isEmpty() ? "" : capital(name) + ": ") + new ChronicleText(w, e.month()).text(e);
	}

	private String text(Event e) {
		return switch (e) {
		case Event.WarDeclared x ->
			realm(x.attacker()) + " declared war on " + realm(x.defender()) + " " + cause(x) + ".";
		case Event.AllyJoined x -> realm(x.ally()) + " joined the war on the side of " + realm(x.leader()) + ".";
		case Event.CallRefused x ->
			realm(x.ally()) + " refused " + realm(x.leader()) + "'s call to arms. Their alliance ended.";
		case Event.Battle x -> battle(x);
		case Event.LeaderKilled x ->
			person(x.person()) + ", general of " + realm(x.realm()) + ", was killed at " + province(x.province()) + ".";
		case Event.SiegeWon x -> province(x.province()) + " fell to " + realm(x.realm())
				+ (x.sacked() ? " and was sacked." : " after " + count(x.months(), "month") + ".");
		case Event.Peace x -> peace(x);
		case Event.Annexed x -> realm(x.winner()) + " annexed " + realm(x.loser()) + ".";
		case Event.RealmFell x -> realm(x.realm()) + " ceased to exist after " + count(x.years(), "year") + ".";
		case Event.Revolt x -> province(x.province()) + " rose against " + realm(x.realm())
				+ (x.people() == World.NONE ? "." : " over the treatment of the " + people(x.people()) + ".");
		case Event.RevoltCrushed x -> realm(x.realm()) + " put down the revolt in " + province(x.province()) + ".";
		case Event.Defected x -> province(x.province()) + " went over to " + realm(x.realm()) + ".";
		case Event.RealmFounded x -> x.company() == World.NONE
				? "The rebels of " + province(x.province()) + " founded " + realm(x.realm()) + " under "
						+ person(x.ruler()) + "."
				: realm(x.company()) + " held " + province(x.province()) + " for two years and founded "
						+ realm(x.realm()) + ".";
		case Event.Succession x -> person(x.ruler()) + " of " + realm(x.realm()) + " died aged " + x.age() + ". "
				+ (x.chosen() ? "The court chose " + person(x.heir()) + "." : person(x.heir()) + " succeeded.");
		case Event.Regency x -> person(x.ruler()) + " of " + realm(x.realm()) + " died aged " + x.age() + ". "
				+ person(x.heir()) + ", aged " + x.heirAge() + ", succeeded under a regency.";
		case Event.NewHouse x ->
			person(x.ruler()) + " of " + realm(x.realm()) + " died aged " + x.age() + " without an heir. "
					+ person(x.newRuler()) + " of " + w.houses.get(x.house()).name() + " took the crown.";
		case Event.PretenderRose x -> person(x.pretender())
				+ (x.exile() ? " returned from exile and claimed the crown of " + realm(x.realm())
						: x.kin() ? ", kin to " + person(x.ruler()) + ", claimed the crown of " + realm(x.realm())
								: ", marshal of " + realm(x.realm()) + ", claimed the crown")
				+ ". " + count(x.provinces(), "province") + " followed.";
		case Event.Usurped x -> person(x.pretender()) + " took the crown of " + realm(x.realm()) + ". "
				+ person(x.old()) + (x.killed() ? " was killed." : " fled.");
		case Event.PretenderFell x ->
			person(x.ruler()) + " of " + realm(x.realm()) + " put down " + person(x.pretender()) + ".";
		case Event.Partition x -> realm(x.realm()) + " was divided. " + person(x.pretender()) + " kept "
				+ provinces(x.provinces()) + " as " + w.realm(x.newRealm()).name + ".";
		case Event.Coup x -> person(x.candidate()) + (x.seized() ? " seized the crown of " + realm(x.realm()) + "."
				: " tried to seize the crown of " + realm(x.realm()) + " and was put to death.");
		case Event.Alliance x -> realm(x.a()) + " and " + realm(x.b()) + " made an alliance.";
		case Event.ClaimPressed x -> realm(x.realm()) + " pressed a claim to " + province(x.province()) + ".";
		case Event.Settled x -> realm(x.realm()) + " settled " + province(x.province()) + ".";
		case Event.Fortified x -> realm(x.realm()) + " fortified " + province(x.province()) + ".";
		case Event.Developed x -> realm(x.realm()) + " improved " + province(x.province()) + ".";
		case Event.Recruited x -> realm(x.realm()) + " raised " + x.men() + " men.";
		case Event.GoodYear x -> province(x.province()) + " had a good year.";
		case Event.PolicyChanged x -> policy(x);
		case Event.Expelled x -> "The last " + people(x.people()) + " left " + province(x.province()) + ".";
		case Event.Plague x -> "Plague struck " + province(x.province()) + ".";
		case Event.FailedHarvest x -> "The harvest failed in " + province(x.province()) + ".";
		case Event.Incursion x -> realm(x.horde()) + " came out of " + province(x.province()) + ".";
		case Event.HordeBroken x -> realm(x.horde()) + " was broken.";
		case Event.HordeSettled x ->
			realm(x.horde()) + " settled in " + province(x.province()) + " and became " + realm(x.realm()) + ".";
		case Event.CompanyRaised x -> realm(x.company()) + " was raised in " + province(x.province()) + ".";
		case Event.Contract x -> realm(x.realm()) + " hired " + realm(x.company()) + (x.province() != World.NONE
				? " to clear " + province(x.province()) + "." : " to fight " + realm(x.enemy()) + ".");
		case Event.LairFormed x -> "Things moved into the wastes of " + province(x.province()) + ".";
		case Event.LairCleared x -> realm(x.company()) + " cleared the lair in " + province(x.province()) + ".";
		case Event.CompanyLost x -> realm(x.company()) + " was destroyed in " + province(x.province()) + ".";
		case Event.Raid x -> "Raiders out of " + province(x.from()) + " struck " + province(x.province()) + ".";
		case Event.Uncovered x -> "An old vault was uncovered in " + province(x.province()) + ".";
		case Event.Bankrupt x -> realm(x.realm()) + " could not pay its debts.";
		case Event.Declined x -> province(x.province()) + " declined.";
		case Event.GreatIncursion x -> "Three hordes came down at once.";
		case Event.LostToWild x -> province(x.province()) + " was lost to the wild.";
		case Event.Coalition x -> realm(x.realm()) + " took the field against " + realm(x.aggressor()) + ".";
		case Event.Rose x -> realm(x.realm()) + " grew in strength.";
		case Event.Waned x -> realm(x.realm()) + " weakened.";
		case Event.EdgeLeft x ->
			x.freeTown() ? province(x.province()) + " broke from " + realm(x.from()) + " and stood alone."
					: province(x.province()) + " went over to " + realm(x.to()) + ".";
		case Event.FellApart x ->
			realm(x.realm()) + " fell apart. " + count(x.provinces(), "province") + " went their own way.";
		case Event.Crowned x -> w.realm(x.realm()).formerName + " took a crown as " + w.realm(x.realm()).name + ".";
		case Event.TroubleBegan x -> switch (x.kind()) {
		case BANDITS -> "Bandits took to the roads of " + province(x.province()) + ".";
		case BEASTS -> "Beasts came down on the farms of " + province(x.province()) + ".";
		case FEUD -> "Two houses of " + province(x.province()) + " came to blows.";
		};
		case Event.TroubleEnded x -> x.by() == Event.Ending.COMPANY ? realm(x.company()) + switch (x.kind()) {
		case BANDITS -> " made the roads of " + province(x.province()) + " safe.";
		case BEASTS -> " hunted out the beasts of " + province(x.province()) + ".";
		case FEUD -> " settled the feud in " + province(x.province()) + ".";
		} : switch (x.kind()) {
		case BANDITS -> "The roads of " + province(x.province()) + " were made safe again.";
		case BEASTS -> "The beasts of " + province(x.province()) + " were hunted out.";
		case FEUD -> "The feud in " + province(x.province()) + " was settled.";
		};
		case Event.Deed x -> x.text();
		case Event.Legend x -> legend(x);
		};
	}

	private String legend(Event.Legend e) {
		return switch (e) {
		case PowerEvents.Raided x -> province(x.province()) + " was struck by " + power(x.power())
				+ (x.coin() > 0 ? ", which carried off " + x.coin() + " gp of " + realm(x.realm()) + "." : ".");
		case PowerEvents.ThingTaken x -> capital(power(x.power()) + " carried off " + switch (x.thing()) {
		case REGALIA -> "the regalia of " + w.houses.get(x.house()).name();
		case BANNER -> "the banner of the garrison of " + province(x.province());
		case BELL -> "the bell of " + province(x.province());
		case KEYS -> "the keys of the gate of " + province(x.province());
		} + ".");
		case PowerEvents.Tribute x ->
			realm(x.realm()) + (x.begun() ? " agreed to pay tribute to " : " could no longer pay its tribute to ")
					+ power(x.power()) + ".";
		case PowerEvents.Hunted x -> realm(x.realm()) + " hunted " + power(x.power()) + " at " + province(x.province())
				+ " for " + count(x.months(), "month") + switch (x.end()) {
				case ON -> " and drove it back into its lair. ";
				case DRIVEN_OFF -> " and was driven off. ";
				case DESTROYED -> " and was destroyed. ";
				case WINTER -> " and left it for the winter. ";
				} + fell(x.losses(), x.months());
		case PowerEvents.Slain x -> realm(x.realm()) + " hunted " + power(x.power()) + " at " + province(x.province())
				+ " for " + count(x.months(), "month") + " and slew it. " + fell(x.losses(), x.months());
		case PowerEvents.AgeTurned x -> capital(age(x.from(), x.power())) + " ended when " + realm(x.realm()) + " slew "
				+ w.powers.get(x.power()).name + " at " + province(w.powers.get(x.power()).lair) + ". "
				+ capital(age(x.to(), x.survivor())) + " began.";
		};
	}

	/** The fallen of a hunt of many months are its running total, and said so. */
	private static String fell(int losses, int months) {
		return String.format("%,d", losses) + (months > 1 ? " fell in all." : " fell.");
	}

	/** "the hydra Gorrak". */
	private String power(int id) {
		Power p = w.powers.get(id);
		return "the " + p.creature.replace('-', ' ') + " " + p.name;
	}

	/** Code design legends, section 4; {@code one} names the Age of a single power. */
	private String age(Age age, int one) {
		return "the Age of " + switch (age) {
		case MYTH -> "Myth";
		case LEGENDS -> "Legends";
		case THREE -> "the Three Powers";
		case TWO -> "the Two";
		case ONE -> w.powers.get(one).name;
		case HEROES -> "Heroes";
		case CROWNS -> "Crowns";
		};
	}

	private String cause(Event.WarDeclared x) {
		return switch (x.cause()) {
		case RECONQUEST -> "to retake " + province(x.province());
		case UNIFY -> "to bring " + province(x.province()) + " under one crown";
		case CLAIM -> "over its claim to " + province(x.province());
		case LIBERATE -> "over the treatment of the " + people(x.people()) + " in " + province(x.province());
		case SUBJUGATE -> "to make it pay tribute";
		case THRONE -> "to press a claim to its throne";
		};
	}

	private String battle(Event.Battle x) {
		String fell = " at " + province(x.province()) + ". " + x.losses() + " fell.";
		return switch (x.outcome()) {
		case WIN -> realm(x.winner()) + " beat " + realm(x.loser()) + fell;
		case ROUT -> realm(x.winner()) + " routed " + realm(x.loser()) + fell;
		case STANDOFF -> realm(x.winner()) + " and " + realm(x.loser()) + " fought at " + province(x.province())
				+ " without a decision. " + x.losses() + " fell.";
		};
	}

	private String peace(Event.Peace x) {
		String winner = realm(x.winner());
		String loser = realm(x.loser());
		return switch (x.terms()) {
		case PROVINCES ->
			winner + " and " + loser + " made peace. " + loser + " gave up " + provinces(x.provinces()) + ".";
		case TRIBUTE -> loser + " agreed to pay tribute to " + winner + ".";
		case PAID -> winner + " and " + loser + " made peace. " + loser + " paid " + x.coin() + " gp.";
		case WHITE -> winner + " and " + loser + " made peace with nothing changed.";
		};
	}

	private String policy(Event.PolicyChanged x) {
		return switch (x.turn()) {
		case OPPRESSED -> realm(x.realm()) + " turned against the " + people(x.people()) + ".";
		case RELENTED -> realm(x.realm()) + " relented toward the " + people(x.people()) + ".";
		case ACCEPTED -> realm(x.realm()) + " accepted the " + people(x.people()) + " as its own.";
		};
	}

	private static String capital(String s) {
		return Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	/** "1 month", "2 months". */
	private static String count(int n, String word) {
		return n + " " + word + (n == 1 ? "" : "s");
	}

	/** "A", "A and B", "A, B and C". */
	private String provinces(List<Integer> ids) {
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < ids.size(); i++) {
			if (i > 0) {
				sb.append(i == ids.size() - 1 ? " and " : ", ");
			}
			sb.append(province(ids.get(i)));
		}
		return sb.toString();
	}

	private String realm(int id) {
		return w.realm(id) == null ? "nobody" : w.realm(id).nameAt(month);
	}

	private String province(int id) {
		return id == World.NONE ? "nowhere" : w.provinces[id].name;
	}

	private String person(int id) {
		return w.person(id) == null ? "nobody" : w.person(id).name;
	}

	private static String people(int id) {
		return Names.people(id);
	}
}
