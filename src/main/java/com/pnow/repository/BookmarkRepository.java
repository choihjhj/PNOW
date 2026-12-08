package com.pnow.repository;

import com.pnow.domain.Bookmark;
import com.pnow.domain.user.User;
import com.pnow.dto.BookmarkListDto;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface BookmarkRepository extends JpaRepository<Bookmark, Long> {
	// userId와 storeId에 해당하는 즐겨찾기 조회
	Bookmark findByUserIdAndStoreId(Long userId, Long storeId);
	
	// 사용자의 즐겨찾기 목록 조회
    // Store + District + City를 함께 조회하여 N+1 방지
	/*
	@Query("SELECT b " +
			"FROM Bookmark b " +
			"JOIN FETCH b.store s " +
			"JOIN FETCH s.district d " +
			"JOIN FETCH d.city c " +
			"WHERE b.user.id = :userId")
	List<Bookmark> findAllByUserIdWithStoreInfo(@Param("userId") Long userId);
	*/
	
	// 즐겨찾기 목록 DTO 조회
    @Query("SELECT new com.pnow.dto.BookmarkListDto(" +
            "b.id, " +
            "s.id, " +
            "s.storeName, " +
            "c.cityName, " +
            "d.districtName, " +
            "s.detailAddress, " +
            "s.openingTime, " +
            "s.closingTime) " +
            "FROM Bookmark b " +
            "JOIN b.store s " +
            "JOIN s.district d " +
            "JOIN d.city c " +
            "WHERE b.user.id = :userId")
    List<BookmarkListDto> findAllByUserIdWithStoreInfo(
            @Param("userId") Long userId
    );

}
