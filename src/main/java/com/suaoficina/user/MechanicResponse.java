package com.suaoficina.user;

public record MechanicResponse(Long id, String name) {

    public static MechanicResponse fromEntity(User user) {
        return new MechanicResponse(user.getId(), user.getName());
    }
}
