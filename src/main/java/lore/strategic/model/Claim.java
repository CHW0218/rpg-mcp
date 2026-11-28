package lore.strategic.model;

/** A claim on a province, expiring at the given month (spec 2.3, 11.6). */
public record Claim(Cause cause, int expires) {
}
