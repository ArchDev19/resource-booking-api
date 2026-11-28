package dev.portfolio.resourcebooking.shared.web;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/**
 * Stable JSON shape for paginated responses. Serializing Spring's {@link Page} directly would tie
 * the API contract to framework internals that change between versions.
 */
public record PageResponse<T>(
    List<T> content, int page, int size, long totalElements, int totalPages) {

  public static <S, T> PageResponse<T> from(Page<S> page, Function<? super S, T> mapper) {
    return new PageResponse<>(
        page.getContent().stream().<T>map(mapper).toList(),
        page.getNumber(),
        page.getSize(),
        page.getTotalElements(),
        page.getTotalPages());
  }
}
