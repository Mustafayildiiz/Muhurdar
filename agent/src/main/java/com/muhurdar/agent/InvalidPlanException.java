package com.muhurdar.agent;

/** The language model wrote no plan that may run. */
final class InvalidPlanException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  InvalidPlanException(String message) {
    super(message);
  }
}
