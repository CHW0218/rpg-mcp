package lore.strategic.model;

import java.util.EnumSet;

/** A ruler, house member, general or leader (spec 2.4, stage 1 spec b.1). */
public final class Person {
	public final int id;
	public final Components components = new Components();
	public final int people;
	public final int birthMonth;
	/** The month the world made them; a ruler or captain may be made grown (the bridge's names). */
	public final int madeMonth;
	public String name = "";
	public int mil;
	public int dip;
	public int adm;
	public boolean zealot;
	public boolean alive = true;
	public int house = World.NONE;
	public int parent = World.NONE;
	/** 0 content to 3 restless. */
	public int ambition;
	public int exiledFrom = World.NONE;
	/** Three traits, never both of a pair, drawn when the person is made (design stage 9, 5.1). */
	public final EnumSet<Trait> temper = EnumSet.noneOf(Trait.class);

	public Person(int id, int people, int birthMonth, int madeMonth) {
		this.id = id;
		this.people = people;
		this.birthMonth = birthMonth;
		this.madeMonth = madeMonth;
	}

	/** Age in whole years at the given month. */
	public int age(int month) {
		return Math.floorDiv(month - birthMonth, WorldTuning.MONTHS_PER_YEAR);
	}
}
