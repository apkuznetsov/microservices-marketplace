package kuznetsov.marketplace.settings.service;


import kuznetsov.marketplace.settings.domain.Setting;
import kuznetsov.marketplace.settings.dto.SettingDto;
import kuznetsov.marketplace.settings.repo.SettingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;


@Service
@RequiredArgsConstructor
public class SettingServiceImpl implements SettingService {

    private final SettingMapper settingMapper;
    private final SettingRepository settingRepo;

    @Override
    public List<SettingDto> findAll() {
        List<Setting> foundSettings = settingRepo.findAll();
        return settingMapper.toDtoList(foundSettings);
    }

}
