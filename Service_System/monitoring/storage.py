from django.conf import settings
from django.core.files.storage import FileSystemStorage
from django.utils.deconstruct import deconstructible


@deconstructible
class PrivateMonitoringStorage(FileSystemStorage):

    def __init__(self):
        super().__init__(
            location=settings.MONITORING_MEDIA_ROOT
        )

    def url(self, name):
        raise NotImplementedError(
            "Monitoring images require authenticated access."
        )