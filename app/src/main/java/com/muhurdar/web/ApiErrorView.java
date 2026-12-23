package com.muhurdar.web;

/** Content of the error box above a form: the user message and the code from docs/12. */
public record ApiErrorView(String message, String code) {}
