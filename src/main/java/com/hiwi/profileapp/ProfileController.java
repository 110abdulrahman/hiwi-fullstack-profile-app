package com.hiwi.profileapp;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ProfileController {

    private final String motivation;

    public ProfileController(@Value("${app.motivation}") String motivation) {
        this.motivation = motivation;
    }

    @GetMapping("/api/profile")
    public Profile getProfile() {
        return new Profile("Abdulrahman Abdulatty", motivation);
    }

}
