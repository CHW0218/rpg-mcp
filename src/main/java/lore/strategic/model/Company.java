package lore.strategic.model;

/** The contract state of a COMPANY realm (spec 2.3, 9). */
public final class Company {
	public CompanyState state = CompanyState.IDLE;
	/** RECLAIM and HOLD: the province. */
	public int target = World.NONE;
	/** RECLAIM and HOLD: the realm that paid for the reclamation, or none. */
	public int sponsor = World.NONE;
	/** WAR: the realm the company fights for. */
	public int employer = World.NONE;
	/** HOLD: consecutive months held without losing a battle. */
	public int holdMonths;
	/** IDLE: months without a contract. */
	public int idleMonths;

	public void becomeIdle() {
		state = CompanyState.IDLE;
		target = World.NONE;
		sponsor = World.NONE;
		employer = World.NONE;
		holdMonths = 0;
		idleMonths = 0;
	}

	public void reclaim(int province, int sponsorRealm) {
		becomeIdle();
		state = CompanyState.RECLAIM;
		target = province;
		sponsor = sponsorRealm;
	}

	public void fightFor(int employerRealm) {
		becomeIdle();
		state = CompanyState.WAR;
		employer = employerRealm;
	}

	/** True while the company is contracted to clear or hold the province. */
	public boolean worksOn(int province) {
		return target == province && (state == CompanyState.RECLAIM || state == CompanyState.HOLD);
	}
}
