package io.github.animusxov.dispatch.auth;

public record LoginResponse(String token, UserDto user) {
}
