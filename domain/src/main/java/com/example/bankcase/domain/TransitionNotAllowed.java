package com.example.bankcase.domain;

public class TransitionNotAllowed extends IllegalStateException {

    public TransitionNotAllowed(String message) {
        super(message);
    }
}
