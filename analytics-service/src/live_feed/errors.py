class DataSourceError(RuntimeError):
    """Raised when an external data source cannot provide a valid response."""


class LiveStoreUnavailable(RuntimeError):
    """Raised when the PostgreSQL live-data store is unavailable."""
