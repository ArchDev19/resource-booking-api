package dev.portfolio.resourcebooking.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CorrelationIdFilterTest {

  private final CorrelationIdFilter filter = new CorrelationIdFilter();

  @Test
  void reusesSafeClientSuppliedIdAndExposesItInMdcAndResponse() throws Exception {
    var request = new MockHttpServletRequest();
    request.addHeader(CorrelationIdFilter.HEADER, "abc-123_x.y");
    var response = new MockHttpServletResponse();
    var mdcDuringRequest = new AtomicReference<String>();

    filter.doFilter(request, response, chainCapturingMdc(mdcDuringRequest));

    assertThat(mdcDuringRequest.get()).isEqualTo("abc-123_x.y");
    assertThat(response.getHeader(CorrelationIdFilter.HEADER)).isEqualTo("abc-123_x.y");
  }

  @Test
  void generatesIdWhenHeaderIsMissing() throws Exception {
    var response = new MockHttpServletResponse();

    filter.doFilter(new MockHttpServletRequest(), response, new MockFilterChain());

    assertThat(UUID.fromString(response.getHeader(CorrelationIdFilter.HEADER))).isNotNull();
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"evil\nINFO forged log line", "<script>", "has space"})
  void replacesUnsafeOrEmptyIdsWithGeneratedUuid(String candidate) {
    String resolved = CorrelationIdFilter.resolveCorrelationId(candidate);

    assertThat(resolved).isNotEqualTo(candidate);
    assertThat(UUID.fromString(resolved)).isNotNull();
  }

  @Test
  void rejectsIdsLongerThan64Characters() {
    assertThat(CorrelationIdFilter.resolveCorrelationId("a".repeat(64))).isEqualTo("a".repeat(64));
    assertThat(CorrelationIdFilter.resolveCorrelationId("a".repeat(65))).hasSize(36);
  }

  @Test
  void clearsMdcAfterRequestEvenWhenChainFails() {
    var failingChain =
        new MockFilterChain() {
          @Override
          public void doFilter(ServletRequest request, ServletResponse response) {
            throw new IllegalStateException("boom");
          }
        };

    try {
      filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), failingChain);
    } catch (Exception expected) {
      // the exception itself is irrelevant; we only care about MDC cleanup
    }

    assertThat(MDC.get(CorrelationIdFilter.MDC_KEY)).isNull();
  }

  private static MockFilterChain chainCapturingMdc(AtomicReference<String> sink) {
    return new MockFilterChain() {
      @Override
      public void doFilter(ServletRequest request, ServletResponse response) {
        sink.set(MDC.get(CorrelationIdFilter.MDC_KEY));
      }
    };
  }
}
