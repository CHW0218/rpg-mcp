package lore.strategic.kernel;

/**
 * A general, or the leader of a horde, company or rebels, dies; a horde or company takes a new
 * leader.
 */
public record KillPerson(int realm, int person) implements Effect {
}
