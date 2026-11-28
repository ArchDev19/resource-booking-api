package dev.portfolio.resourcebooking.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.portfolio.resourcebooking.IntegrationTest;
import dev.portfolio.resourcebooking.support.AuthTestSupport;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Many requests refresh the <em>same</em> token at the same instant, as a client bug or an attacker
 * racing the victim might. Exactly one request may win, and because the others are reuse, the
 * winner's new token must end up revoked as well.
 */
@IntegrationTest
class RefreshTokenConcurrencyIT {

  private static final int THREADS = 8;

  @Autowired AuthService authService;

  @RepeatedTest(3)
  void exactlyOneConcurrentRefreshWinsAndTheFamilyEndsRevoked() throws Exception {
    String email = AuthTestSupport.uniqueEmail();
    authService.register(email, AuthTestSupport.PASSWORD, "Racer");
    String sharedToken = authService.login(email, AuthTestSupport.PASSWORD).refreshToken();

    List<String> successors = new ArrayList<>();
    int failures = 0;
    CountDownLatch start = new CountDownLatch(1);
    try (ExecutorService pool = Executors.newFixedThreadPool(THREADS)) {
      List<Future<String>> results = new ArrayList<>();
      for (int i = 0; i < THREADS; i++) {
        results.add(
            pool.submit(() -> {
              start.await();
              return authService.refresh(sharedToken).refreshToken();
            }));
      }
      start.countDown();
      for (Future<String> result : results) {
        try {
          successors.add(result.get());
        } catch (java.util.concurrent.ExecutionException ex) {
          assertThat(ex.getCause()).isInstanceOf(InvalidRefreshTokenException.class);
          failures++;
        }
      }
    }

    assertThat(successors).hasSize(1);
    assertThat(failures).isEqualTo(THREADS - 1);
    assertThatThrownBy(() -> authService.refresh(successors.getFirst()))
        .isInstanceOf(InvalidRefreshTokenException.class);
  }
}
