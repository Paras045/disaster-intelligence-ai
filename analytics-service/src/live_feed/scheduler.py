import logging
import threading
from collections.abc import Callable, Sequence

from .job import LiveFeedJob
from .models import StationLocation

LOGGER = logging.getLogger(__name__)


class LiveFeedScheduler:
    def __init__(
        self,
        job: LiveFeedJob,
        station_provider: Callable[[], Sequence[StationLocation]],
        interval_seconds: int = 12 * 60 * 60,
        initial_delay_seconds: int = 30,
    ):
        if interval_seconds not in (12 * 60 * 60, 24 * 60 * 60):
            raise ValueError("Live feed interval must be 12 or 24 hours")
        self._job = job
        self._station_provider = station_provider
        self._interval_seconds = interval_seconds
        self._initial_delay_seconds = max(0, initial_delay_seconds)
        self._stop_event = threading.Event()
        self._thread: threading.Thread | None = None

    def start(self) -> None:
        if self._thread is not None and self._thread.is_alive():
            return
        self._stop_event.clear()
        self._thread = threading.Thread(
            target=self._run,
            name="live-feed-refresh",
            daemon=True,
        )
        self._thread.start()

    def stop(self) -> None:
        self._stop_event.set()
        if self._thread is not None:
            self._thread.join(timeout=10)

    def _run(self) -> None:
        if self._stop_event.wait(self._initial_delay_seconds):
            return
        while not self._stop_event.is_set():
            try:
                self._job.refresh(self._station_provider())
            except Exception:
                LOGGER.exception("Live feed refresh failed; scheduler will retry")
            if self._stop_event.wait(self._interval_seconds):
                return
