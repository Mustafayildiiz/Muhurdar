package com.muhurdar.llm;

/** The language model gave no answer. The message holds no secret and may be shown. */
public class LlmException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Why there is no answer. */
  public enum Reason {
    /** Not reachable or too busy; it may work later. */
    UNAVAILABLE,
    /** The request is not accepted, for example because of a wrong key; it will not work later. */
    REFUSED,
    /** The model stopped before the answer was complete. */
    NO_ANSWER
  }

  private final Reason reason;

  public LlmException(Reason reason, String message) {
    super(message);
    this.reason = reason;
  }

  public Reason reason() {
    return reason;
  }
}
