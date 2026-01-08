package com.spring.logitrack.mapper;

import com.spring.logitrack.dto.category.CategoryCreateDTO;
import com.spring.logitrack.dto.category.CategoryResponseDTO;
import com.spring.logitrack.entity.Category;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

@Mapper(componentModel = "spring")
public interface CategoryMapper {

    CategoryMapper INSTANCE = Mappers.getMapper(CategoryMapper.class);

    Category toEntity(CategoryCreateDTO dto);

    CategoryResponseDTO toResponse(Category category);
}
