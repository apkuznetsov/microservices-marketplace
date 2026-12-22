package kuznetsov.marketplace.settings.service;


import kuznetsov.marketplace.settings.dto.SettingDto;

import java.util.List;

public interface SettingService {

    List<SettingDto> findAll();

}
