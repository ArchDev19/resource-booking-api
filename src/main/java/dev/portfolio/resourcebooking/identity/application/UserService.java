package dev.portfolio.resourcebooking.identity.application;

import dev.portfolio.resourcebooking.identity.domain.UserAccount;
import dev.portfolio.resourcebooking.identity.domain.UserAccountRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

  private final UserAccountRepository users;

  UserService(UserAccountRepository users) {
    this.users = users;
  }

  @Transactional(readOnly = true)
  public UserAccount getById(UUID id) {
    return users.findById(id).orElseThrow(UserNotFoundException::new);
  }
}
