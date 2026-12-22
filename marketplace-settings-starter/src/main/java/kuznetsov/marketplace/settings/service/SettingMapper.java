package kuznetsov.marketplace.settings.service;

import kuznetsov.marketplace.settings.domain.Setting;
import kuznetsov.marketplace.settings.dto.SettingDto;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface SettingMapper {

    SettingDto toDto(Setting entity);

    List<SettingDto> toDtoList(List<Setting> entityList);

}
