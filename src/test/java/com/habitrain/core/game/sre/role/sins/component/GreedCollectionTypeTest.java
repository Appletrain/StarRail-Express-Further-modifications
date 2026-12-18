package com.habitrain.core.game.sre.role.sins.component;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GreedCollectionTypeTest {
    @Test void photoStacksAndSinglePhotosShareOneKindButAlbumsRemainDistinct() {
        String photo = GreedComponent.CollectionKind.of("exposure:photograph");
        assertEquals(photo, GreedComponent.CollectionKind.of("exposure:stacked_photographs"));
        assertNotEquals(photo, GreedComponent.CollectionKind.of("exposure:album"));
        assertNotEquals(photo, GreedComponent.CollectionKind.of("other:stacked_photographs"));
    }
}
