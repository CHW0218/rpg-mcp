package lore.strategic.model;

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

	/** Battle results from the winner's view. */
	enum Outcome {
		ROUT, WIN, STANDOFF
	}

	/** Peace terms. */
	enum Terms {
		PROVINCES, TRIBUTE, PAID, WHITE
	}

	/** Policy changes. */
	enum Turn {
		OPPRESSED, RELENTED, ACCEPTED
	}

	record WarDeclared(int month, int attacker, int defender, Cause cause, int province, int people) implements Event {
	}

	record AllyJoined(int month, int ally, int leader) implements Event {
	}

	record CallRefused(int month, int ally, int leader) implements Event {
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
	}

	record Coup(int month, int candidate, int realm, boolean seized) implements Event {
	}

	record Alliance(int month, int a, int b) implements Event {
	}

	record ClaimPressed(int month, int realm, int province) implements Event {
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
	}

	record FellApart(int month, int realm, int provinces) implements Event {
	}
}
