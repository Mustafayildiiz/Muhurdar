package com.muhurdar.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Start page after login. It only shows the application shell until the dashboard issue. */
@Controller
public class DashboardController {

  @GetMapping("/")
  public String dashboard() {
    return "dashboard";
  }
}
