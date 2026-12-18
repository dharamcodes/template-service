package com.example.app.common.identifier;

import com.example.app.common.identifier.annotation.Base32IdGen;
import com.example.app.common.identifier.annotation.Identifier;
import com.example.app.exception.ServerException;
import com.example.app.exception.constant.ErrorType;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.mapping.event.AbstractMongoEventListener;
import org.springframework.data.mongodb.core.mapping.event.BeforeConvertEvent;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
@RequiredArgsConstructor
public class Base32IdGenListener extends AbstractMongoEventListener<Object> {

    private static final ClassValue<Optional<Field>> IDENTIFIER_FIELD_CACHE =
            new ClassValue<>() {
                @Override
                protected Optional<Field> computeValue(Class<?> type) {
                    if (!type.isAnnotationPresent(Base32IdGen.class)) {
                        return Optional.empty();
                    }
                    return Arrays.stream(type.getDeclaredFields())
                            .filter(field -> field.isAnnotationPresent(Identifier.class))
                            .findFirst()
                            .map(field -> {
                                field.setAccessible(true);
                                return field;
                            });
                }
            };

    private final MongoBase32IdGen mongoBase32IdGen;

    @Override
    public void onBeforeConvert(BeforeConvertEvent<Object> event) {
        Object entity = event.getSource();
        IDENTIFIER_FIELD_CACHE.get(entity.getClass()).ifPresent(field -> assignIdIfNull(field, entity));
    }

    private void assignIdIfNull(Field field, Object entity) {
        try {
            Object current = field.get(entity);
            if (current == null || (current instanceof String text && !StringUtils.hasText(text))) {
                field.set(entity, mongoBase32IdGen.generateId());
            }
        } catch (IllegalAccessException e) {
            throw new ServerException(ErrorType.INTERNAL_ERROR, e);
        }
    }
}
