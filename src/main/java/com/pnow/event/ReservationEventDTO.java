package com.pnow.event;

import com.pnow.dto.ReservationRequestDto;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public class ReservationEventDTO {

	private final String email;
    private final ReservationRequestDto requestDTO;
    private final String status;
}
