package vn.edu.library.server.service;

import vn.edu.library.common.dto.ActivityLogDto;
import vn.edu.library.common.dto.StatsSummaryDto;
import vn.edu.library.common.protocol.StatusCode;
import vn.edu.library.server.dao.ActivityLogDao;
import vn.edu.library.server.dao.StatsDao;
import vn.edu.library.server.session.SessionManager;

import java.sql.SQLException;
import java.util.List;

public class StatsService {
    private final StatsDao statsDao;
    private final ActivityLogDao logDao;
    private final SessionManager sessionManager;

    public StatsService(StatsDao statsDao, ActivityLogDao logDao, SessionManager sessionManager) {
        this.statsDao = statsDao;
        this.logDao = logDao;
        this.sessionManager = sessionManager;
    }

    public StatsSummaryDto getSummary() {
        try {
            return statsDao.getSummary(sessionManager.getOnlineCount());
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi thống kê: " + e.getMessage());
        }
    }

    public List<ActivityLogDto> listLogs(int limit) {
        try {
            return logDao.listRecent(limit);
        } catch (SQLException e) {
            throw new ServiceException(StatusCode.INTERNAL_ERROR, "Lỗi tải nhật ký hoạt động: " + e.getMessage());
        }
    }
}
