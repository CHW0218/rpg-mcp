package lore.strategic.kernel;

/** A change to state that other modules read to make decisions (spec a.4). */
public sealed interface Effect permits ChangeOwner, ChangeController, SetRuler, KillPerson, FoundRealm, EndRealm,
		RaiseArmy, RemoveArmy, GrantClaim, AddCore, CreateSite, Pay {
}
