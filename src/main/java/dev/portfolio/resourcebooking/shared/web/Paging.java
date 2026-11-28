package dev.portfolio.resourcebooking.shared.web;

/**
 * Page size bounds shared by every list endpoint. Controllers take {@code page} and {@code size} as
 * validated parameters and choose the sort order themselves. Clients cannot pass arbitrary sort
 * properties, which would otherwise allow sorting by unindexed or internal columns.
 */
public final class Paging {

  public static final int DEFAULT_SIZE = 20;
  public static final int MAX_SIZE = 100;

  private Paging() {}
}
