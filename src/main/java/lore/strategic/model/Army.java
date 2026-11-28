package lore.strategic.model;

import lore.strategic.kernel.Components;

/**
 * An army (spec 2.5). Orders are a destination and the months left before the next step is taken.
 */
public final class Army {
	public final int id;
	public final Components components = new Components();
	public int realm;
	public int size;
	/** The size the army was raised with; a horde army grows up to a multiple of it (spec 7.3). */
	public final int startSize;
	public int leader = World.NONE;
	public int province;
	/** The month the army entered its province. */
	public int arrival;
	public int destination = World.NONE;
	public int monthsLeft;
	/** The month of the army's last battle; an army fights at most one battle a month. */
	public int lastBattle = World.NEVER;

	public Army(int id, int realm, int size, int province, int arrival) {
		this.id = id;
		this.realm = realm;
		this.size = size;
		this.startSize = size;
		this.province = province;
		this.arrival = arrival;
	}

	public boolean hasOrders() {
		return destination != World.NONE;
	}

	public void orderTo(int province) {
		destination = province;
		monthsLeft = 0;
	}

	public void clearOrders() {
		destination = World.NONE;
		monthsLeft = 0;
	}
}
