package lore.strategic.kernel;

import lore.strategic.model.Claim;

/** A realm gains a claim on a province. */
public record GrantClaim(int realm, int province, Claim claim) implements Effect {
}
