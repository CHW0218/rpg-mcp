package lore.strategic.kernel;

import lore.strategic.model.World;

/**
 * Applies an {@link Effect}: each case is the code that made that change at its call sites before.
 */
public final class Effects {
	private Effects() {
	}

	public static void apply(World w, Effect e) {
		switch (e) {
		case ChangeOwner c -> Realms.transfer(w, w.provinces[c.province()], c.owner());
		case ChangeController c -> w.provinces[c.province()].controller = c.controller();
		case SetRuler s -> Persons.enthrone(w, w.realm(s.realm()), w.person(s.person()));
		case KillPerson k -> Leaders.die(w, w.realm(k.realm()), w.person(k.person()));
		case FoundRealm f -> Foundation.found(w, f.kind(), w.provinces[f.province()], w.realm(f.founders()),
				f.stability(), f.treasury());
		case EndRealm r -> Realms.remove(w, w.realm(r.realm()));
		case RaiseArmy a -> w.addArmy(a.realm(), a.size(), a.province()).leader = a.leader();
		case RemoveArmy a -> Armies.destroy(w, a.army());
		case GrantClaim g -> w.realm(g.realm()).claims.put(g.province(), g.claim());
		case AddCore c -> w.provinces[c.province()].cores.add(c.realm());
		case CreateSite c -> w.provinces[c.province()].addSite(c.site());
		case Pay p -> {
			w.realm(p.from()).treasury -= p.amount();
			w.realm(p.to()).treasury += p.amount();
		}
		}
	}
}
