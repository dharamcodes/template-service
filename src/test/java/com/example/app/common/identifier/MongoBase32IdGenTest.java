package com.example.app.common.identifier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.app.common.identifier.annotation.Base32IdGen;
import com.example.app.common.identifier.annotation.Identifier;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.mapping.event.BeforeConvertEvent;

class MongoBase32IdGenTest {

    @Base32IdGen
    static class AnnotatedEntity {
        @Identifier private String identifier;
    }

    @Base32IdGen
    static class AnnotatedWithoutIdField {
        private String name;
    }

    static class PlainEntity {
        private String id;
    }

    @Test
    @DisplayName("Should generate high-entropy 80-bit A4U Crockford Base32 identifiers")
    void shouldGenerateNonEnumerableBase32Ids() {
        MongoBase32IdGen generator = new MongoBase32IdGen();
        Set<String> generated = new HashSet<>();
        for (int i = 0; i < 50; i++) {
            String id = generator.generateId();
            assertThat(id).matches("^A4U[0-9A-HJKMNP-TV-Z]{16}$");
            generated.add(id);
        }
        assertThat(generated).hasSize(50);
    }

    @Test
    @DisplayName("Should populate @Identifier field via Base32IdGenListener when annotated and null or blank")
    void shouldPopulateIdentifierViaListener() {
        MongoBase32IdGen generator = mock(MongoBase32IdGen.class);
        when(generator.generateId()).thenReturn("A4U0123456789ABCDEF");
        Base32IdGenListener listener = new Base32IdGenListener(generator);

        PlainEntity plain = new PlainEntity();
        listener.onBeforeConvert(new BeforeConvertEvent<>(plain, "plain"));
        listener.onBeforeConvert(new BeforeConvertEvent<>(new AnnotatedWithoutIdField(), "noId"));
        verifyNoInteractions(generator);

        AnnotatedEntity entity = new AnnotatedEntity();
        entity.identifier = "   ";
        listener.onBeforeConvert(new BeforeConvertEvent<>(entity, "annotated"));
        assertThat(entity.identifier).isEqualTo("A4U0123456789ABCDEF");

        listener.onBeforeConvert(new BeforeConvertEvent<>(entity, "annotated"));
        verify(generator).generateId();
    }
}
