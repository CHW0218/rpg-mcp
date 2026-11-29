package lore.strategic.model;

/** The deeds of the powers of the wild (code design legends, sections 3 and 4). */
public final class PowerEvents {
	private PowerEvents() {
	}

	/** What a power takes from a town, by its state: its owners want it back. */
	public enum Thing {
		REGALIA, BANNER, BELL, KEYS
	}

	/** A power harmed a province and took coin from its owner; minor unless {@code named}. */
	public record Raided(int month, int power, int province, int realm, int coin,
			boolean named) implements Event.Legend {
		@Override
		public boolean minor() {
			return !named;
		}
	}

	/** {@code house}: the owner's ruling house, whose regalia these are if a capital's. */
	public record ThingTaken(int month, int power, int province, int realm, Thing thing,
			int house) implements Event.Legend {
	}

	/** A realm began to pay a power tribute, or could no longer pay it. */
	public record Tribute(int month, int power, int realm, boolean begun) implements Event.Legend {
	}

	/** How a hunt stands after a month's battle: ON when the hunters drove the power back. */
	public enum Hunt {
		ON, DRIVEN_OFF, DESTROYED, WINTER
	}

	/**
	 * A month's battle of a hunt: its months and the hunters fallen so far; a battle the hunt goes
	 * on from is minor, the one that ends it is the hunt's line.
	 */
	public record Hunted(int month, int power, int realm, int province, int months, int losses,
			Hunt end) implements Event.Legend {
		@Override
		public boolean minor() {
			return end == Hunt.ON;
		}
	}

	/** The hunt that slew a power: its months and the hunters fallen. */
	public record Slain(int month, int power, int realm, int province, int months, int losses) implements Event.Legend {
	}

	/** {@code survivor}: the one great power left when the new Age is named for it, else NONE. */
	public record AgeTurned(int month, Age from, Age to, int power, int realm, int survivor) implements Event.Legend {
	}
}
