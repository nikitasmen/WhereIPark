FROM python:3.12-alpine
COPY server.py /app/server.py
VOLUME /data
USER nobody
EXPOSE 8000
CMD ["python", "-u", "/app/server.py"]
