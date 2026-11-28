package lore.strategic.model;

import lore.strategic.kernel.Components;
import lore.strategic.kernel.WorldTuning;

/** A ruler, heir, general or leader (spec 2.4). */
public final class Person {
	public final int id;
	public final Components components = new Components();
	public final int people;
	public final int birthMonth;
	public String name = "";
	public int mil;
	public int dip;
	public int adm;
	public boolean zealot;
	public boolean alive = true;

	public Person(int id, int people, int birthMonth) {
		this.id = id;
		this.people = people;
		this.birthMonth = birthMonth;
	}

	/** Age in whole years at the given month. */
	public int age(int month) {
		return Math.floorDiv(month - birthMonth, WorldTuning.MONTHS_PER_YEAR);
	}
}
