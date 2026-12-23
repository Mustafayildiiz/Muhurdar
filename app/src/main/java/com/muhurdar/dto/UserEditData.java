package com.muhurdar.dto;

/** A user as the edit form shows it: the API view plus the interface language. */
public record UserEditData(UserResponse user, String locale) {}
