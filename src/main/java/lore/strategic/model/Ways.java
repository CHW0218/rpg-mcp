package lore.strategic.model;

import java.util.List;

/**
 * A people's ways: three values it honours and two it scorns, none in both (design stage 9, 5.1).
 */
public record Ways(List<Value> honours, List<Value> scorns) {
}
