package com.codingshuttle.projects.airBnbApp.entity;

import jakarta.persistence.Embeddable;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;

@Getter
@Setter
@Embeddable
public class HotelContactInfo implements Serializable    {
    private String address;
    private String phoneNumber;
    private String email;
    private String location;
}
