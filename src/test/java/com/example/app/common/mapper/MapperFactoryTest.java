package com.example.app.common.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.app.exception.ServerException;
import com.example.app.exception.constant.ErrorType;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MapperFactoryTest {

    @Test
    @DisplayName("Should resolve registered mapper and throw MAPPER_NOT_FOUND for unknown or null type")
    void shouldResolveMapperAndThrowWhenMissing() {
        BaseMapper<?, ?, ?> authMapper = mock(BaseMapper.class);
        when(authMapper.getType()).thenReturn(MapperType.AUTH_MAPPER);

        MapperFactory<BaseMapper<?, ?, ?>> factory = new MapperFactory<>(List.of(authMapper));

        assertThat(factory.getMapper(MapperType.AUTH_MAPPER)).isSameAs(authMapper);
        assertThatThrownBy(() -> factory.getMapper(MapperType.ACCOUNT_MAPPER))
                .isInstanceOf(ServerException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.MAPPER_NOT_FOUND);
        assertThatThrownBy(() -> factory.getMapper(null))
                .isInstanceOf(ServerException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.MAPPER_NOT_FOUND);
    }
}
