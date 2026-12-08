package com.pnow.dto;

import java.time.LocalTime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor  //기본생성자
@AllArgsConstructor //모든생성자
public class BookmarkListDto {
	private Long bookmarkId;
//	private Long userId;
    private Long storeId;
    private String storeName;
    private String cityName;
    private String districtName;
    private String detailAddress;
    private LocalTime openingTime;
    private LocalTime closingTime;

}
