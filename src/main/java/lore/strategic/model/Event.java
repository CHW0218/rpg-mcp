package lore.strategic.model;

import java.util.Arrays;
import java.util.List;

/**
 * Every state change that matters (spec 12). Ids refer to the world's provinces, realms, persons
 * and peoples.
 */
public sealed interface Event {
	int month();

	/** Minor events appear in the chronicle only with --verbose. */
	default boolean minor() {
		return false;
	}

	/**
	 * Road days its news travels: a minor event near, any other everywhere (stage 8, section 3).
	 */
	default int reach() {
		return minor() ? WorldTuning.NEAR_NEWS_DAYS : Integer.MAX_VALUE;
	}

	/** Who may have it: open unless it is a court's own dealing (stage 8, section 0). */
	default Circle circle() {
		return Circle.OPEN;
	}

	/** Open to anyone it has reached, or closed to the courts whose dealing it is. */
	enum Circle {
		OPEN, CLOSED
	}

	/** By default an event names its province and its horde, realm, company, winner and loser. */
	default int province() {
		return World.NONE;
	}

	default int horde() {
		return World.NONE;
	}

	default int realm() {
		return World.NONE;
	}

	default int company() {
		return World.NONE;
	}

	default int winner() {
		return World.NONE;
	}

	default int loser() {
		return World.NONE;
	}

	default List<Integer> namedProvinces() {
		return ids(province());
	}

	default List<Integer> namedRealms() {
		return ids(horde(), realm(), company(), winner(), loser());
	}

	private static List<Integer> ids(int ... ids) {
		return Arrays.stream(ids).filter(id -> id != World.NONE).boxed().toList();
	}

	/** Battle results from the winner's view. */
	enum Outcome {
		ROUT, WIN, STANDOFF
	}

	/** Peace terms. */
	enum Terms {
		PROVINCES, TRIBUTE, PAID, WHITE
	}

	/** What ended a trouble. */
	enum Ending {
		FADED, ARMY, PARTY, COMPANY
	}

	/** Policy changes. */
	enum Turn {
		OPPRESSED, RELENTED, ACCEPTED
	}

	record WarDeclared(int month, int attacker, int defender, Cause cause, int province, int people) implements Event {
		@Override
		public List<Integer> namedRealms() {
			return ids(attacker, defender);
		}
	}

	record AllyJoined(int month, int ally, int leader) implements Event {
		@Override
		public List<Integer> namedRealms() {
			return ids(ally, leader);
		}
	}

	record CallRefused(int month, int ally, int leader) implements Event {
		@Override
		public Circle circle() {
			return Circle.CLOSED;
		}

		@Override
		public List<Integer> namedRealms() {
			return ids(ally, leader);
		}
	}

	record Battle(int month, int province, Outcome outcome, int winner, int loser, int losses,
			boolean leaderKilled) implements Event {
		@Override
		public boolean minor() {
			return losses < WorldTuning.NOTABLE_BATTLE_LOSSES && !leaderKilled;
		}
	}

	record LeaderKilled(int month, int person, int realm, int province) implements Event {
	}

	record SiegeWon(int month, int province, int realm, int months, boolean sacked, boolean capital) implements Event {
		@Override
		public boolean minor() {
			return !capital && !sacked;
		}
	}

	record Peace(int month, Terms terms, int winner, int loser, List<Integer> provinces, int coin) implements Event {
		@Override
		public List<Integer> namedProvinces() {
			return provinces;
		}
	}

	record Annexed(int month, int winner, int loser) implements Event {
	}

	record RealmFell(int month, int realm, int years) implements Event {
	}

	record Revolt(int month, int province, int realm, int people) implements Event {
	}

	record RevoltCrushed(int month, int realm, int province) implements Event {
	}

	record Defected(int month, int province, int realm) implements Event {
	}

	record RealmFounded(int month, int province, int realm, int ruler, int company) implements Event {
	}

	record Succession(int month, int ruler, int realm, int age, int heir, boolean chosen) implements Event {
	}

	record Regency(int month, int ruler, int realm, int age, int heir, int heirAge) implements Event {
	}

	record NewHouse(int month, int ruler, int realm, int age, int newRuler, int house) implements Event {
	}

	/**
	 * {@code kin}: the pretender is of the ruling house, not the marshal; {@code exile}: came home.
	 */
	record PretenderRose(int month, int pretender, int ruler, int realm, int provinces, boolean kin,
			boolean exile) implements Event {
	}

	record Usurped(int month, int pretender, int realm, int old, boolean killed) implements Event {
	}

	record PretenderFell(int month, int ruler, int realm, int pretender) implements Event {
	}

	record Partition(int month, int realm, int pretender, List<Integer> provinces, int newRealm) implements Event {
		@Override
		public List<Integer> namedProvinces() {
			return provinces;
		}

		@Override
		public List<Integer> namedRealms() {
			return List.of(realm, newRealm);
		}
	}

	record Coup(int month, int candidate, int realm, boolean seized) implements Event {
	}

	record Alliance(int month, int a, int b) implements Event {
		@Override
		public List<Integer> namedRealms() {
			return ids(a, b);
		}
	}

	record ClaimPressed(int month, int realm, int province) implements Event {
		@Override
		public Circle circle() {
			return Circle.CLOSED;
		}

		@Override
		public boolean minor() {
			return true;
		}
	}

	record Settled(int month, int realm, int province) implements Event {
	}

	record Fortified(int month, int realm, int province) implements Event {
		@Override
		public boolean minor() {
			return true;
		}
	}

	record Developed(int month, int realm, int province) implements Event {
		@Override
		public boolean minor() {
			return true;
		}
	}

	record Recruited(int month, int realm, int men) implements Event {
		@Override
		public Circle circle() {
			return Circle.CLOSED;
		}

		@Override
		public boolean minor() {
			return true;
		}
	}

	record GoodYear(int month, int province) implements Event {
		@Override
		public boolean minor() {
			return true;
		}
	}

	record PolicyChanged(int month, int realm, int people, Turn turn) implements Event {
	}

	record Expelled(int month, int people, int province) implements Event {
	}

	record Plague(int month, int province) implements Event {
	}

	record FailedHarvest(int month, int province) implements Event {
		@Override
		public boolean minor() {
			return true;
		}
	}

	record Incursion(int month, int horde, int province) implements Event {
	}

	record HordeBroken(int month, int horde) implements Event {
	}

	record HordeSettled(int month, int horde, int province, int realm) implements Event {
	}

	record CompanyRaised(int month, int company, int province) implements Event {
		@Override
		public boolean minor() {
			return true;
		}
	}

	record Contract(int month, int realm, int company, int province, int enemy) implements Event {
		@Override
		public Circle circle() {
			return Circle.CLOSED;
		}

		@Override
		public List<Integer> namedRealms() {
			return ids(realm, company, enemy);
		}
	}

	record LairFormed(int month, int province) implements Event {
	}

	record LairCleared(int month, int company, int province) implements Event {
	}

	record CompanyLost(int month, int company, int province) implements Event {
	}

	record Raid(int month, int from, int province) implements Event {
		@Override
		public boolean minor() {
			return true;
		}

		@Override
		public List<Integer> namedProvinces() {
			return List.of(from, province);
		}
	}

	record Uncovered(int month, int province) implements Event {
	}

	record Bankrupt(int month, int realm) implements Event {
	}

	record Declined(int month, int province) implements Event {
		@Override
		public boolean minor() {
			return true;
		}
	}

	record GreatIncursion(int month) implements Event {
	}

	record LostToWild(int month, int province) implements Event {
	}

	record Crowned(int month, int realm) implements Event {
	}

	record Coalition(int month, int realm, int aggressor) implements Event {
		@Override
		public List<Integer> namedRealms() {
			return ids(realm, aggressor);
		}
	}

	record Rose(int month, int realm) implements Event {
		@Override
		public boolean minor() {
			return true;
		}
	}

	record Waned(int month, int realm) implements Event {
		@Override
		public boolean minor() {
			return true;
		}
	}

	record EdgeLeft(int month, int province, int from, int to, boolean freeTown) implements Event {
		@Override
		public List<Integer> namedRealms() {
			return ids(from, to);
		}
	}

	record FellApart(int month, int realm, int provinces) implements Event {
	}

	record TroubleBegan(int month, int province, TroubleKind kind, int severity) implements Event {
		@Override
		public boolean minor() {
			return true;
		}
	}

	/** {@code company}: the company that ended it, or NONE. */
	record TroubleEnded(int month, int province, TroubleKind kind, Ending by, int company) implements Event {
		@Override
		public boolean minor() {
			return true;
		}
	}

	/** The deeds of the powers of the wild, kept in their own file. */
	sealed interface Legend extends Event permits PowerEvents.Raided, PowerEvents.ThingTaken, PowerEvents.Tribute,
			PowerEvents.Hunted, PowerEvents.Slain, PowerEvents.AgeTurned {
		int power();
	}

	/**
	 * What the party did, as the bridge words it; {@code day} is its day of the month and
	 * {@code site} the event that made the site it emptied, or NONE; a claim is minor.
	 */
	record Deed(int month, int day, int province, int realm, int site, String text, boolean minor) implements Event {
	}
}
