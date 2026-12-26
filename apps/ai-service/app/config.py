from pathlib import Path
from pydantic_settings import BaseSettings, SettingsConfigDict

_AI_SERVICE_DIR = Path(__file__).resolve().parent.parent
_REPO_ROOT = _AI_SERVICE_DIR.parent.parent


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=(
            str(_AI_SERVICE_DIR / ".env"),
            str(_REPO_ROOT / ".env"),
        ),
        extra="ignore",
    )

    app_env: str = "local"
    default_country: str = "IN"
    default_currency: str = "INR"
    default_locale: str = "en-IN"
    mongodb_uri: str = "mongodb://localhost:27017/rentmate"
    mongodb_database: str = "rentmate"
    api_base_url: str = "http://localhost:8080"
    jwt_issuer: str = "rentmate-ai"
    jwt_access_secret: str = "local-dev-only-secret-change-in-production-32chars"
    cors_allowed_origins: str = "http://localhost:3000"
    llm_provider: str = "gemini"
    llm_api_key: str = ""
    llm_chat_model: str = "gemini-2.5-flash"
    embedding_provider: str = "gemini"
    embedding_api_key: str = ""
    embedding_model: str = "text-embedding-004"
    embedding_dimensions: int = 768


settings = Settings()
