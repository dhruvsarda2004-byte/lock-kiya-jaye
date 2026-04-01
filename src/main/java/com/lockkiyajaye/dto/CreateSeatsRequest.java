package com.lockkiyajaye.dto;

import jakarta.validation.constraints.NotNull;

public class CreateSeatsRequest {
    @NotNull
    private Integer count;

    public Integer getCount() {
        return count;
    }

    public void setCount(Integer count) {
        this.count = count;
    }
}

