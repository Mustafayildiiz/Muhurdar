package com.muhurdar.api;

import com.muhurdar.dto.UserProfileResponse;
import com.muhurdar.service.UserService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** User REST endpoints. */
@RestController
@RequestMapping("/api/users")
public class UserController {

  private final UserService userService;

  public UserController(UserService userService) {
    this.userService = userService;
  }

  @GetMapping("/me")
  public UserProfileResponse me() {
    return userService.currentProfile();
  }
}
