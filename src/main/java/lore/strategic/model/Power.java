package lore.strategic.model;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * A power of the wild (code design legends, section 2): an actor with a temper, a lair and a hoard.
 * A class, not the design's record, because its sleep, hoard and tribute change.
 */
public final class Power {
	public enum Rank {
		GREAT, LESSER
	}

	public final int id;
	public final Rank rank;
	/** Its stat block in the installed rules, under srd5e:creature/. */
	public final String creature;
	public final String name;
	public final int lair;
	public final EnumSet<Trait> temper;
	/** Its strength against hunters, counted in men: worn down by battle, regained in sleep. */
	public int might;
	/** Asleep before {@code asleepUntil}; awake from then until {@code sleepsAt}. */
	public int asleepUntil, sleepsAt;
	/** The coin of its hoard; {@code things}: the events by which it took things of note. */
	public int hoard;
	public final List<Integer> things = new ArrayList<>();
	/** The realm that pays it tribute, or NONE. */
	public int tributeFrom = World.NONE;
	public boolean alive = true;

	public Power(int id, Rank rank, String creature, String name, int lair, EnumSet<Trait> temper, int might) {
		this.id = id;
		this.rank = rank;
		this.creature = creature;
		this.name = name;
		this.lair = lair;
		this.temper = temper;
		this.might = might;
	}

	public boolean awake(int month) {
		return alive && month >= asleepUntil && month < sleepsAt;
	}
}
