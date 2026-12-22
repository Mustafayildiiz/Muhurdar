package com.muhurdar.service;

import com.muhurdar.core.security.CurrentUser;
import com.muhurdar.dto.UserProfileResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** User related use cases shared by the web and REST controllers. */
@Service
public class UserService {

  private final CurrentUser currentUser;

  public UserService(CurrentUser currentUser) {
    this.currentUser = currentUser;
  }

  @Transactional(readOnly = true)
  public UserProfileResponse currentProfile() {
    return UserProfileResponse.from(currentUser.require());
  }
}
