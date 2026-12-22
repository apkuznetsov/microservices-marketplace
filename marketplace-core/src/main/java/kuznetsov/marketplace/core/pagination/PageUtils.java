package kuznetsov.marketplace.core.pagination;

import kuznetsov.marketplace.core.exception.ServiceException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

public final class PageUtils {

    private PageUtils() {
    }

    public static Pageable pageOf(int pageNum, int pageSize) {
        --pageNum;
        if (pageNum < 0) {
            throw new ServiceException(PageErrorCode.NOT_POSITIVE_PAGE_NUMBER);
        }
        return PageRequest.of(pageNum, pageSize);
    }

}
