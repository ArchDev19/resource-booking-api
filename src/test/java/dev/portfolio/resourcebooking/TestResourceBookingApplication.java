package dev.portfolio.resourcebooking;

import org.springframework.boot.SpringApplication;

/** Runs the app locally against a throwaway Testcontainers database (no compose needed). */
public class TestResourceBookingApplication {

  public static void main(String[] args) {
    SpringApplication.from(ResourceBookingApplication::main)
        .with(TestcontainersConfiguration.class)
        .run(args);
  }
}
