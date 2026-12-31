package ru.erdc.isup.supportbot.security.client;

import org.springframework.cloud.openfeign.FeignClient;
import ru.erdc.isup.current.client.CurrentDataClient;

/** Feign-доступ к существующему клиентскому API current-data. */
@FeignClient(value = "current-data")
public interface CurrentDataFeignClient extends CurrentDataClient {
}
