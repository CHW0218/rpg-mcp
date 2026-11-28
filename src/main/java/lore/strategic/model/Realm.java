package lore.strategic.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeMap;
import java.util.TreeSet;

/** A realm (spec 2.3). Its armies are held by the world and found by realm id. */
public final class Realm {
	public final int id;
	public final Components components = new Components();
	/** Fixed, except that a CITY may take a crown and become a KINGDOM (spec 16 item 12). */
	public RealmKind kind;
	public final int people;
	public final int foundedMonth;
	public String name = "";
	/** The name a crowned CITY bore until the month it took its crown. */
	public String formerName = "";
	public int crownedMonth = World.NEVER;
	public boolean alive = true;
	public int capital = World.NONE;
	/** The ruler of a KINGDOM or CITY; the leader of a HORDE, COMPANY or REBELS. */
	public int ruler = World.NONE;
	public int house = World.NONE;
	/** The living members of the ruling house other than the ruler (stage 1 spec b.1). */
	public final List<Integer> kin = new ArrayList<>();
	public double legitimacy;
	/** The month the ruler was seated. */
	public int reignStart;
	/** Wars won and lost this reign. */
	public int warsWon, warsLost;
	public int crisisUntil = World.NEVER;
	/** For a pretender's realm, the crown realm it is at war with. */
	public int pretenderOf = World.NONE;
	public int lastSuccession = World.NEVER;
	public final List<Integer> generals = new ArrayList<>();
	public boolean regency;
	public int treasury;
	public int manpower;
	/** Max manpower and monthly income, as last computed by the economy (spec 5.2). */
	public int maxManpower;
	public int income;
	public int stability;
	public double exhaustion;
	public final Policy[] policy = new Policy[WorldTuning.PEOPLES];
	public final List<OpinionMod> modifiers = new ArrayList<>();
	public final TreeSet<Integer> alliances = new TreeSet<>();
	/** Other realm id to the month the truce ends. */
	public final TreeMap<Integer, Integer> truces = new TreeMap<>();
	public int overlord = World.NONE;
	/** Province id to the claim on it. */
	public final TreeMap<Integer, Claim> claims = new TreeMap<>();
	/** THRONE claims: target realm id to the month the claim expires (spec 11.1). */
	public final TreeMap<Integer, Integer> throneClaims = new TreeMap<>();
	public Ambition ambition = Ambition.EXPAND;
	public int lastRevoltYear = World.NEVER;
	public int lastBankruptMonth = World.NEVER;
	/** COMPANY only, else null. */
	public final Company company;
	/** REBELS only, else null. */
	public final Rebellion rebellion;

	public Realm(int id, RealmKind kind, int people, int foundedMonth) {
		this.id = id;
		this.kind = kind;
		this.people = people;
		this.foundedMonth = foundedMonth;
		this.company = kind == RealmKind.COMPANY ? new Company() : null;
		this.rebellion = kind == RealmKind.REBELS ? new Rebellion() : null;
		Arrays.fill(policy, Policy.TOLERATED);
		policy[WorldTuning.WILD_PEOPLE] = Policy.OPPRESSED;
		policy[people] = Policy.ACCEPTED;
	}

	/** The realm's name as it was in a given month. */
	public String nameAt(int month) {
		return month <= crownedMonth ? formerName : name;
	}

	/** A CITY becomes a KINGDOM under a new name. */
	public void crown(String newName, int month) {
		formerName = name;
		crownedMonth = month;
		name = newName;
		kind = RealmKind.KINGDOM;
	}

	public boolean oppresses(int people) {
		return policy[people] == Policy.OPPRESSED;
	}

	public boolean underTruce(int other, int month) {
		Integer end = truces.get(other);
		return end != null && month < end;
	}

	public void addStability(int delta) {
		stability = Math.clamp(stability + delta, WorldTuning.STABILITY_MIN, WorldTuning.STABILITY_MAX);
	}

	public void addExhaustion(double delta) {
		exhaustion = Math.clamp(exhaustion + delta, 0.0, WorldTuning.EXHAUSTION_MAX);
	}

	public void addModifier(int other, ModKind kind) {
		modifiers.add(new OpinionMod(other, kind));
	}
}
