
from __future__ import annotations

import os
import json
import re
import shutil
import secrets
import logging
import platform
from datetime import datetime, timezone, timedelta
from typing import Optional, List

import bcrypt
import uvicorn
from openai import OpenAI
from fastapi import FastAPI, HTTPException, UploadFile, File, Depends, Request
from fastapi.responses import HTMLResponse, JSONResponse, FileResponse
from fastapi.middleware.cors import CORSMiddleware
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel
from sqlalchemy import (
    create_engine, Column, String, Text, DateTime, Boolean,
    Integer, ForeignKey, JSON, Float, func, text, inspect
)
from sqlalchemy.orm import declarative_base, sessionmaker

import chromadb
from chromadb.utils import embedding_functions

try:
    import nest_asyncio
    nest_asyncio.apply()
except ImportError:
    pass

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
log = logging.getLogger("hyg")


# ============================================
# КОНФИГ
# ============================================
POLZA_API_KEY = os.environ.get("POLZA_API_KEY", "")
POLZA_MODEL = os.environ.get("POLZA_MODEL", "deepseek/deepseek-chat")
POLZA_BASE_URL = "https://polza.ai/api/v1/"

PORT = int(os.environ.get("PORT", 10000))
HOST = os.environ.get("HOST", "127.0.0.0")

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
UPLOADS_DIR = os.path.join(BASE_DIR, "uploads")
TEMPLATES_DIR = os.path.join(BASE_DIR, "templates")
os.makedirs(UPLOADS_DIR, exist_ok=True)
os.makedirs(TEMPLATES_DIR, exist_ok=True)


# ============================================
# БАЗА ДАННЫХ
# ============================================
def get_local_db_path() -> str:
    if platform.system() == "Android":
        try:
            from android.storage import app_storage_path
            base = app_storage_path()
        except Exception:
            base = "/data/data/org.hyg.portal/files"
    else:
        base = BASE_DIR
    os.makedirs(base, exist_ok=True)
    return os.path.join(base, "hyg_portal.db")


LOCAL_DB_PATH = get_local_db_path()
DATABASE_URL = f"sqlite:///{LOCAL_DB_PATH}"
log.info(f"SQLite БД: {LOCAL_DB_PATH}")

engine = create_engine(
    DATABASE_URL,
    connect_args={"check_same_thread": False},
    echo=False,
    pool_pre_ping=True,
)
SessionLocal = sessionmaker(autocommit=False, autoflush=False, bind=engine)
Base = declarative_base()


# ============================================
# ВЕКТОРНАЯ БД
# ============================================
CHROMA_PATH = os.path.join(os.path.dirname(LOCAL_DB_PATH), "chroma_db")
os.makedirs(CHROMA_PATH, exist_ok=True)

embedding_fn = embedding_functions.SentenceTransformerEmbeddingFunction(
    model_name="paraphrase-multilingual-MiniLM-L12-v2"
)

chroma_client = chromadb.PersistentClient(path=CHROMA_PATH)

# Две отдельные коллекции — чтобы не пересекались ID
memory_collection = chroma_client.get_or_create_collection(
    name="hyg_memories",
    embedding_function=embedding_fn,
    metadata={"hnsw:space": "cosine"},
)

lore_collection = chroma_client.get_or_create_collection(
    name="hyg_lore",
    embedding_function=embedding_fn,
    metadata={"hnsw:space": "cosine"},
)

log.info(f"ChromaDB: {CHROMA_PATH}")


# ============================================
# МОДЕЛИ
# ============================================
class User(Base):
    __tablename__ = "users"
    id = Column(Integer, primary_key=True)
    username = Column(String(100), unique=True, nullable=False, index=True)
    password_hash = Column(String(200), nullable=False)
    avatar = Column(String(500))
    bio = Column(Text)
    display_name = Column(String(100))
    created_at = Column(DateTime, default=datetime.utcnow)
    updated_at = Column(DateTime, default=datetime.utcnow, onupdate=datetime.utcnow)
    api_keys = Column(JSON, default=dict)
    active_persona_id = Column(Integer)


class UserSession(Base):
    __tablename__ = "sessions"
    id = Column(Integer, primary_key=True)
    user_id = Column(Integer, ForeignKey("users.id"), nullable=False)
    session_token = Column(String(255), unique=True, nullable=False, index=True)
    created_at = Column(DateTime, default=datetime.utcnow)
    expires_at = Column(DateTime, nullable=False)


class World(Base):
    __tablename__ = "worlds"
    id = Column(Integer, primary_key=True)
    name = Column(String(100), nullable=False)
    description = Column(Text)
    genre = Column(String(50))
    setting = Column(Text)
    rules = Column(Text)
    avatar = Column(String(500))
    is_public = Column(Boolean, default=False)
    created_at = Column(DateTime, default=datetime.utcnow)
    updated_at = Column(DateTime, default=datetime.utcnow, onupdate=datetime.utcnow)
    created_by = Column(Integer, ForeignKey("users.id"))


class Room(Base):
    __tablename__ = "rooms"
    id = Column(Integer, primary_key=True)
    name = Column(String(100), nullable=False)
    description = Column(Text)
    created_at = Column(DateTime, default=datetime.utcnow)
    updated_at = Column(DateTime, default=datetime.utcnow, onupdate=datetime.utcnow)
    owner_id = Column(Integer, ForeignKey("users.id"))
    world_id = Column(Integer)
    lorebook_id = Column(Integer)
    members = Column(JSON, default=list)


class Faction(Base):
    __tablename__ = "factions"
    id = Column(Integer, primary_key=True)
    name = Column(String(100), nullable=False)
    type = Column(String(50))
    description = Column(Text)
    history = Column(Text)
    goals = Column(Text)
    ideology = Column(Text)
    leader_id = Column(Integer)
    avatar = Column(String(500))
    influence = Column(Integer, default=5)
    territory = Column(String(200))
    motto = Column(String(200))
    created_at = Column(DateTime, default=datetime.utcnow)
    updated_at = Column(DateTime, default=datetime.utcnow, onupdate=datetime.utcnow)
    world_id = Column(Integer, ForeignKey("worlds.id"), nullable=False)
    user_id = Column(Integer, ForeignKey("users.id"), nullable=False)


class Character(Base):
    __tablename__ = "characters"
    id = Column(Integer, primary_key=True)
    name = Column(String(100), nullable=False)
    role = Column(String(100))
    description = Column(Text)
    personality = Column(Text)
    backstory = Column(Text)
    appearance = Column(Text)
    greeting = Column(Text)
    avatar = Column(String(500))
    is_public = Column(Boolean, default=False)
    created_at = Column(DateTime, default=datetime.utcnow)
    updated_at = Column(DateTime, default=datetime.utcnow, onupdate=datetime.utcnow)
    user_id = Column(Integer, ForeignKey("users.id"))
    world_id = Column(Integer)
    key_traits = Column(Text)
    room_id = Column(Integer, ForeignKey("rooms.id"))
    faction_id = Column(Integer, ForeignKey("factions.id"))
    faction_rank = Column(String(50))


class CharacterRelationship(Base):
    __tablename__ = "character_relationships"
    id = Column(Integer, primary_key=True)
    character_id = Column(Integer, ForeignKey("characters.id"), nullable=False)
    related_character_id = Column(Integer, ForeignKey("characters.id"), nullable=False)
    relationship_type = Column(String(50), nullable=False)
    description = Column(Text)
    strength = Column(Integer, default=5)
    created_at = Column(DateTime, default=datetime.utcnow)
    updated_at = Column(DateTime, default=datetime.utcnow, onupdate=datetime.utcnow)


class FactionRelationship(Base):
    __tablename__ = "faction_relationships"
    id = Column(Integer, primary_key=True)
    faction_id = Column(Integer, ForeignKey("factions.id"), nullable=False)
    related_faction_id = Column(Integer, ForeignKey("factions.id"), nullable=False)
    relation_type = Column(String(20), nullable=False)
    description = Column(Text)
    strength = Column(Integer, default=5)
    created_at = Column(DateTime, default=datetime.utcnow)
    updated_at = Column(DateTime, default=datetime.utcnow, onupdate=datetime.utcnow)


class Persona(Base):
    __tablename__ = "personas"
    id = Column(Integer, primary_key=True)
    name = Column(String(100), nullable=False)
    age = Column(Integer)
    appearance = Column(Text)
    personality = Column(Text)
    backstory = Column(Text)
    skills = Column(Text)
    goal = Column(Text)
    avatar = Column(String(500))
    is_active = Column(Boolean, default=True)
    created_at = Column(DateTime, default=datetime.utcnow)
    updated_at = Column(DateTime, default=datetime.utcnow, onupdate=datetime.utcnow)
    user_id = Column(Integer, ForeignKey("users.id"))
    world_id = Column(Integer)


class Memory(Base):
    __tablename__ = "memories"
    id = Column(Integer, primary_key=True)
    content = Column(Text, nullable=False)
    memory_type = Column(String(20), default="personal")
    importance = Column(Float, default=1.0)
    is_auto = Column(Boolean, default=False)
    created_at = Column(DateTime, default=datetime.utcnow)
    updated_at = Column(DateTime, default=datetime.utcnow, onupdate=datetime.utcnow)
    persona_id = Column(Integer)
    character_id = Column(Integer)
    user_id = Column(Integer, ForeignKey("users.id"))
    chat_id = Column(Integer)


class ChatHistory(Base):
    __tablename__ = "chat_histories"
    id = Column(Integer, primary_key=True)
    user_message = Column(Text, nullable=False)
    bot_response = Column(Text, nullable=False)
    timestamp = Column(DateTime, default=datetime.utcnow)
    persona_id = Column(Integer)
    character_id = Column(Integer)
    world_id = Column(Integer)
    user_id = Column(Integer, ForeignKey("users.id"))


class LoreEntry(Base):
    __tablename__ = "lore_entries"
    id = Column(Integer, primary_key=True)
    title = Column(String(200), nullable=False)
    content = Column(Text, nullable=False)
    category = Column(String(50))
    tags = Column(JSON, default=list)
    is_public = Column(Boolean, default=False)
    created_at = Column(DateTime, default=datetime.utcnow)
    updated_at = Column(DateTime, default=datetime.utcnow, onupdate=datetime.utcnow)
    user_id = Column(Integer, ForeignKey("users.id"))
    character_id = Column(Integer)
    world_id = Column(Integer)
    room_id = Column(Integer)
    lore_type = Column(String(30), default="general")
    importance = Column(Integer, default=1)
    related_entities = Column(JSON, default=list)
    timeline_date = Column(String(50))
    location = Column(String(200))
    is_secret = Column(Boolean, default=False)
    subcategory = Column(String(50))


class RoomChatMessage(Base):
    __tablename__ = "room_chat_messages"
    id = Column(Integer, primary_key=True)
    room_id = Column(Integer, ForeignKey("rooms.id"), nullable=False)
    user_id = Column(Integer, ForeignKey("users.id"), nullable=False)
    character_id = Column(Integer, ForeignKey("characters.id"))
    sender_type = Column(String(20), nullable=False)
    sender_name = Column(String(100), nullable=False)
    content = Column(Text, nullable=False)
    timestamp = Column(DateTime, default=datetime.utcnow)


class UserMemory(Base):
    __tablename__ = "user_memories"
    id = Column(Integer, primary_key=True)
    user_id = Column(Integer, ForeignKey("users.id"), nullable=False)
    fact = Column(Text, nullable=False)
    category = Column(String(50), default="general")
    created_at = Column(DateTime, default=datetime.utcnow)
    updated_at = Column(DateTime, default=datetime.utcnow, onupdate=datetime.utcnow)


class MemoryHierarchy(Base):
    __tablename__ = "memory_hierarchy"
    id = Column(Integer, primary_key=True)
    user_id = Column(Integer, ForeignKey("users.id"), nullable=False)
    content = Column(Text, nullable=False)
    memory_type = Column(String(20), default="short")
    importance = Column(Float, default=1.0)
    category = Column(String(50))
    character_id = Column(Integer, ForeignKey("characters.id"))
    world_id = Column(Integer, ForeignKey("worlds.id"))
    created_at = Column(DateTime, default=datetime.utcnow)
    last_accessed = Column(DateTime, default=datetime.utcnow)
    access_count = Column(Integer, default=0)
    is_forgotten = Column(Boolean, default=False)


class MemoryConsolidation(Base):
    __tablename__ = "memory_consolidation"
    id = Column(Integer, primary_key=True)
    user_id = Column(Integer, ForeignKey("users.id"), nullable=False)
    summary = Column(Text, nullable=False)
    source_memory_ids = Column(JSON, default=list)
    created_at = Column(DateTime, default=datetime.utcnow)
    is_active = Column(Boolean, default=True)


# ============================================
# СОЗДАНИЕ ТАБЛИЦ + МИГРАЦИИ
# ============================================
try:
    Base.metadata.create_all(bind=engine)
    log.info("Таблицы SQLite созданы/проверены")
except Exception as e:
    log.error(f"Ошибка создания таблиц: {e}")


def check_and_fix_db():
    migrations = {
        "characters": {"room_id": "INTEGER", "faction_id": "INTEGER",
                       "faction_rank": "TEXT", "key_traits": "TEXT"},
        "lore_entries": {"lore_type": "TEXT DEFAULT 'general'", "subcategory": "TEXT",
                         "location": "TEXT", "timeline_date": "TEXT",
                         "importance": "INTEGER DEFAULT 1",
                         "is_secret": "BOOLEAN DEFAULT 0", "related_entities": "JSON"},
        "memory_hierarchy": {"world_id": "INTEGER"},
    }
    try:
        with engine.connect() as conn:
            insp = inspect(engine)
            for table, cols in migrations.items():
                if not insp.has_table(table):
                    continue
                existing = [c["name"] for c in insp.get_columns(table)]
                for name, typ in cols.items():
                    if name not in existing:
                        try:
                            conn.execute(text(f"ALTER TABLE {table} ADD COLUMN {name} {typ}"))
                            conn.commit()
                            log.info(f"Миграция: {table}.{name} добавлена")
                        except Exception as e:
                            log.warning(f"Не удалось добавить {table}.{name}: {e}")
    except Exception as e:
        log.error(f"Ошибка миграции: {e}")


check_and_fix_db()


# ============================================
# СЕССИИ
# ============================================
def create_session(user_id: int) -> str:
    token = secrets.token_urlsafe(32)
    expires = datetime.utcnow() + timedelta(days=7)
    with SessionLocal() as db:
        db.query(UserSession).filter(UserSession.user_id == user_id).delete()
        db.add(UserSession(user_id=user_id, session_token=token, expires_at=expires))
        db.commit()
    return token


def get_user_by_token(token: str) -> Optional[User]:
    if not token:
        return None
    with SessionLocal() as db:
        s = db.query(UserSession).filter(
            UserSession.session_token == token,
            UserSession.expires_at > datetime.utcnow(),
        ).first()
        if not s:
            return None
        return db.query(User).filter(User.id == s.user_id).first()


def delete_session(token: str):
    with SessionLocal() as db:
        db.query(UserSession).filter(UserSession.session_token == token).delete()
        db.commit()


# ============================================
# AI КЛИЕНТ
# ============================================
def get_ai_client(user: Optional[User]) -> tuple[OpenAI, str]:
    api_key = POLZA_API_KEY
    model = POLZA_MODEL
    if user and user.api_keys:
        api_key = user.api_keys.get("polza") or api_key
        model = user.api_keys.get("model") or model
    if not api_key:
        raise HTTPException(400, "API ключ не настроен. Укажите POLZA_API_KEY или сохраните ключ в профиле.")
    return OpenAI(api_key=api_key, base_url=POLZA_BASE_URL), model


# ============================================
# ПАМЯТЬ И СЕМАНТИЧЕСКИЙ ПОИСК
# ============================================
def save_user_fact(user_id: int, fact: str, category: str = "general"):
    if not fact or len(fact.strip()) < 3:
        return
    with SessionLocal() as db:
        exists = db.query(UserMemory).filter(
            UserMemory.user_id == user_id,
            UserMemory.fact == fact,
        ).first()
        if not exists:
            db.add(UserMemory(user_id=user_id, fact=fact, category=category))
            db.commit()


def load_user_memories(user_id: int, limit: int = 20) -> list[str]:
    with SessionLocal() as db:
        rows = db.query(UserMemory).filter(
            UserMemory.user_id == user_id
        ).order_by(UserMemory.created_at.desc()).limit(limit).all()
        return [r.fact for r in rows]


def _mem_chroma_id(memory_id: int) -> str:
    return f"mh_{memory_id}"


def save_hierarchical_memory(user_id, content, memory_type="short",
                              importance=1.0, category="general",
                              character_id=None) -> int:
    with SessionLocal() as db:
        m = MemoryHierarchy(
            user_id=user_id, content=content, memory_type=memory_type,
            importance=importance, category=category, character_id=character_id,
        )
        db.add(m)
        db.commit()
        db.refresh(m)
        mid = m.id

    try:
        memory_collection.add(
            documents=[content],
            metadatas=[{
                "user_id": user_id,
                "character_id": character_id or 0,
                "type": memory_type,
                "importance": importance,
                "category": category or "general",
            }],
            ids=[_mem_chroma_id(mid)],
        )
    except Exception as e:
        log.warning(f"ChromaDB add error: {e}")

    return mid


def search_relevant_memory_semantic(user_id: int, query: str,
                                    character_id: int = None,
                                    limit: int = 5) -> list[dict]:
    try:
        where_filter: dict = {"user_id": user_id}
        if character_id:
            where_filter["character_id"] = character_id

        results = memory_collection.query(
            query_texts=[query], n_results=limit, where=where_filter
        )
        memories = []
        if results and results.get("documents") and results["documents"][0]:
            for i, doc in enumerate(results["documents"][0]):
                meta = results["metadatas"][0][i] if results.get("metadatas") else {}
                memories.append({
                    "content": doc,
                    "type": meta.get("type", "short"),
                    "importance": meta.get("importance", 1.0),
                    "category": meta.get("category", "general"),
                })
        return memories
    except Exception as e:
        log.error(f"Semantic search error: {e}")
        return []


def get_relevant_memory(user_id, character_id=None, limit=10):
    with SessionLocal() as db:
        q = db.query(MemoryHierarchy).filter(
            MemoryHierarchy.user_id == user_id,
            MemoryHierarchy.is_forgotten == False,
        )
        if character_id:
            q = q.filter(MemoryHierarchy.character_id == character_id)
        rows = q.order_by(
            MemoryHierarchy.importance.desc(),
            MemoryHierarchy.last_accessed.desc(),
        ).limit(limit).all()
        result = [
            {"content": r.content, "type": r.memory_type,
             "importance": r.importance, "category": r.category}
            for r in rows
        ]
        for r in rows:
            r.last_accessed = datetime.utcnow()
            r.access_count = (r.access_count or 0) + 1
        db.commit()
        return result


# ============================================
# АНАЛИЗ КАНОНА
# ============================================
def analyze_personality_style(character: Character) -> str:
    style = ""
    p = (character.personality or "").lower()
    if any(w in p for w in ["весел", "жизнерад", "оптимист", "шут"]):
        style += "\n- Ты часто шутишь."
    if any(w in p for w in ["мрач", "серьёз", "суров", "угрюм"]):
        style += "\n- Ты сдержан."
    if any(w in p for w in ["романтик", "нежн", "ласков"]):
        style += "\n- Ты склонен к романтике."
    if any(w in p for w in ["резк", "прям", "груб"]):
        style += "\n- Ты говоришь прямо."
    if any(w in p for w in ["умн", "интеллектуал", "книг"]):
        style += "\n- Ты используешь сложные фразы."
    return style


def check_canon_compliance(response: str, character: Character) -> tuple[bool, list[str]]:
    """Мягкая проверка канона. Не запускает перегенерацию без явных нарушений."""
    if not character.key_traits:
        return True, []
    traits = [t.strip().lower() for t in character.key_traits.split(",") if t.strip()]
    violations = []
    low = response.lower()
    for trait in traits:
        if trait.startswith("не "):
            forbidden = trait[3:].strip()
            if forbidden and len(forbidden) > 2 and forbidden in low:
                violations.append(f"нарушена черта: {trait}")
    # Явный выход из роли
    if re.search(r"\b(я\s+(?:всего\s+лишь\s+)?(?:ии|искусственный интеллект|языковая модель|бот))\b", low):
        violations.append("явный выход из роли")
    return (len(violations) == 0), violations


def is_empty_response(text: str) -> bool:
    if not text or len(text.strip()) < 15:
        return True
    low = text.lower().strip()
    # Явно пустые шаблоны
    empty_patterns = [
        "я не знаю", "не знаю что сказать", "не могу ответить",
        "я не понимаю", "извини, я не могу",
    ]
    if len(text.split()) <= 4:
        for p in empty_patterns:
            if low.startswith(p):
                return True
    return False


# ============================================
# FASTAPI
# ============================================
app = FastAPI(title="H.Y.G. Portal")
app.mount("/uploads", StaticFiles(directory=UPLOADS_DIR), name="uploads")
app.add_middleware(
    CORSMiddleware,
    allow_origins=["http://localhost:3000", "http://127.0.0.0:10000"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


# ============================================
# PYDANTIC
# ============================================
class RegisterRequest(BaseModel):
    username: str
    password: str


class LoginRequest(BaseModel):
    username: str
    password: str


class CharacterCreate(BaseModel):
    name: str
    role: Optional[str] = None
    description: Optional[str] = None
    personality: Optional[str] = None
    backstory: Optional[str] = None
    appearance: Optional[str] = None
    greeting: Optional[str] = None
    avatar: Optional[str] = None
    is_public: Optional[bool] = False
    world_id: Optional[int] = None
    key_traits: Optional[str] = None
    room_id: Optional[int] = None
    faction_id: Optional[int] = None
    faction_rank: Optional[str] = None


class WorldCreate(BaseModel):
    name: str
    description: Optional[str] = None
    genre: Optional[str] = None
    setting: Optional[str] = None
    rules: Optional[str] = None
    is_public: Optional[bool] = False
    avatar: Optional[str] = None


class PersonaCreate(BaseModel):
    name: str
    age: Optional[int] = None
    appearance: Optional[str] = None
    personality: Optional[str] = None
    backstory: Optional[str] = None
    skills: Optional[str] = None
    goal: Optional[str] = None
    avatar: Optional[str] = None
    world_id: Optional[int] = None


class MemoryCreate(BaseModel):
    content: str
    importance: Optional[float] = 1.0
    memory_type: Optional[str] = "personal"
    character_id: Optional[int] = None


class LoreCreate(BaseModel):
    title: str
    content: str
    category: Optional[str] = None
    tags: Optional[List[str]] = []
    character_id: Optional[int] = None
    world_id: Optional[int] = None
    room_id: Optional[int] = None
    lore_type: Optional[str] = "general"
    importance: Optional[int] = 1
    related_entities: Optional[List[int]] = []
    timeline_date: Optional[str] = None
    location: Optional[str] = None
    is_secret: Optional[bool] = False
    subcategory: Optional[str] = None


class RoomCreate(BaseModel):
    name: str
    description: Optional[str] = None
    world_id: Optional[int] = None
    lorebook_id: Optional[int] = None


class ChatRequest(BaseModel):
    message: str
    character_id: int
    persona_id: Optional[int] = None
    temperature: Optional[float] = 0.8
    mode: Optional[str] = "all"
    max_tokens: Optional[int] = 1500


class RelationshipCreate(BaseModel):
    character_id: int
    related_character_id: int
    relationship_type: str
    description: Optional[str] = None
    strength: Optional[int] = 5


class ApiKeysUpdate(BaseModel):
    keys: dict


class EditMessageRequest(BaseModel):
    message_id: int
    new_content: str
    is_bot: bool


class GenerateRequest(BaseModel):
    prompt: str
    world_id: Optional[int] = None


class RegenerateRequest(BaseModel):
    character_id: int
    persona_id: Optional[int] = None
    user_message: str
    temperature: Optional[float] = 0.8
    mode: Optional[str] = "all"
    max_tokens: Optional[int] = 1500


class FactionCreate(BaseModel):
    name: str
    type: Optional[str] = None
    description: Optional[str] = None
    history: Optional[str] = None
    goals: Optional[str] = None
    ideology: Optional[str] = None
    leader_id: Optional[int] = None
    avatar: Optional[str] = None
    influence: Optional[int] = 5
    territory: Optional[str] = None
    motto: Optional[str] = None
    world_id: int


class FactionRelationshipCreate(BaseModel):
    faction_id: int
    related_faction_id: int
    relation_type: str
    description: Optional[str] = None
    strength: Optional[int] = 5


class RoomCharacterRequest(BaseModel):
    character_id: int


class RoomChatRequest(BaseModel):
    message: str


# ============================================
# ЗАВИСИМОСТИ
# ============================================
def require_user(request: Request) -> User:
    token = request.query_params.get("token")
    user = get_user_by_token(token) if token else None
    if not user:
        raise HTTPException(401, "Не авторизован")
    return user


# ============================================
# AUTH
# ============================================
@app.post("/api/register")
async def register(req: RegisterRequest):
    if len(req.username.strip()) < 3:
        return JSONResponse({"error": "Имя минимум 3 символа"}, 400)
    if len(req.password) < 4:
        return JSONResponse({"error": "Пароль минимум 4 символа"}, 400)

    with SessionLocal() as db:
        if db.query(User).filter(User.username == req.username).first():
            return JSONResponse({"error": "Имя уже занято"}, 400)
        hashed = bcrypt.hashpw(req.password.encode(), bcrypt.gensalt()).decode()
        user = User(username=req.username, password_hash=hashed, display_name=req.username)
        db.add(user)
        db.commit()
        db.refresh(user)
        user_id, username = user.id, user.username

        persona = Persona(name=req.username, user_id=user_id)
        db.add(persona)
        db.commit()
        db.refresh(persona)
        user.active_persona_id = persona.id
        db.commit()

    token = create_session(user_id)
    return {"success": True, "user_id": user_id, "username": username, "token": token}


@app.post("/api/login")
async def login(req: LoginRequest):
    with SessionLocal() as db:
        user = db.query(User).filter(User.username == req.username).first()
        if not user:
            return JSONResponse({"error": "Пользователь не найден"}, 404)
        if not bcrypt.checkpw(req.password.encode(), user.password_hash.encode()):
            return JSONResponse({"error": "Неверный пароль"}, 401)
        user_id, username = user.id, user.username

    token = create_session(user_id)
    return {"success": True, "user_id": user_id, "username": username, "token": token}


@app.post("/api/logout")
async def logout(token: str):
    delete_session(token)
    return {"success": True}


# ============================================
# UPLOAD
# ============================================
ALLOWED_EXT = {"png", "jpg", "jpeg", "gif", "webp", "svg"}


@app.post("/api/upload")
async def upload_file(file: UploadFile = File(...)):
    try:
        ext = file.filename.split(".")[-1].lower() if "." in file.filename else "png"
        if ext not in ALLOWED_EXT:
            return JSONResponse({"error": "Недопустимый формат файла"}, 400)
        filename = f"{secrets.token_hex(8)}_{int(datetime.utcnow().timestamp())}.{ext}"
        path = os.path.join(UPLOADS_DIR, filename)
        with open(path, "wb") as buf:
            shutil.copyfileobj(file.file, buf)
        return {"url": f"/uploads/{filename}"}
    except Exception as e:
        log.error(f"Upload error: {e}")
        return JSONResponse({"error": f"Ошибка загрузки: {e}"}, 500)


# ============================================
# ПЕРСОНАЖИ
# ============================================
def _char_dict(c: Character) -> dict:
    return {
        "id": c.id, "name": c.name, "role": c.role, "description": c.description,
        "personality": c.personality, "backstory": c.backstory, "appearance": c.appearance,
        "greeting": c.greeting, "avatar": c.avatar, "is_public": c.is_public,
        "world_id": c.world_id, "key_traits": c.key_traits, "room_id": c.room_id,
        "faction_id": c.faction_id, "faction_rank": c.faction_rank,
    }


@app.get("/api/characters")
async def get_characters(user: User = Depends(require_user)):
    with SessionLocal() as db:
        chars = db.query(Character).filter(Character.user_id == user.id).all()
        return [_char_dict(c) for c in chars]


@app.get("/api/characters/public")
async def get_public_characters(limit: int = 20):
    with SessionLocal() as db:
        chars = db.query(Character).filter(Character.is_public == True).limit(limit).all()
        return [{"id": c.id, "name": c.name, "role": c.role,
                 "avatar": c.avatar, "user_id": c.user_id} for c in chars]


@app.get("/api/characters/relationship-types")
async def relationship_types():
    return {"types": [
        {"value": "friend", "label": "👫 Друг"},
        {"value": "best_friend", "label": "💛 Лучший друг"},
        {"value": "enemy", "label": "⚔️ Враг"},
        {"value": "rival", "label": "🏆 Соперник"},
        {"value": "family", "label": "👨‍👩‍👧‍👦 Семья"},
        {"value": "love", "label": "❤️ Любовь"},
        {"value": "crush", "label": "💕 Влюблённость"},
        {"value": "mentor", "label": "📚 Наставник"},
        {"value": "student", "label": "🎓 Ученик"},
        {"value": "ally", "label": "🤝 Союзник"},
        {"value": "neutral", "label": "😐 Нейтральный"},
    ]}


@app.post("/api/characters")
async def create_character(char: CharacterCreate, user: User = Depends(require_user)):
    with SessionLocal() as db:
        new = Character(**char.model_dump(), user_id=user.id)
        db.add(new)
        db.commit()
        db.refresh(new)
        return {"id": new.id, "name": new.name, "success": True}


@app.get("/api/characters/{char_id}")
async def get_character(char_id: int, user: User = Depends(require_user)):
    with SessionLocal() as db:
        c = db.query(Character).filter(
            Character.id == char_id, Character.user_id == user.id
        ).first()
        if not c:
            return JSONResponse({"error": "Не найден"}, 404)
        return _char_dict(c)


@app.put("/api/characters/{char_id}")
async def update_character(char_id: int, char: CharacterCreate,
                            user: User = Depends(require_user)):
    with SessionLocal() as db:
        c = db.query(Character).filter(
            Character.id == char_id, Character.user_id == user.id
        ).first()
        if not c:
            return JSONResponse({"error": "Не найден"}, 404)
        for k, v in char.model_dump().items():
            setattr(c, k, v)
        c.updated_at = datetime.utcnow()
        db.commit()
        return {"success": True}


@app.delete("/api/characters/{char_id}")
async def delete_character(char_id: int, user: User = Depends(require_user)):
    with SessionLocal() as db:
        c = db.query(Character).filter(
            Character.id == char_id, Character.user_id == user.id
        ).first()
        if not c:
            return JSONResponse({"error": "Не найден"}, 404)
        db.query(CharacterRelationship).filter(
            (CharacterRelationship.character_id == char_id) |
            (CharacterRelationship.related_character_id == char_id)
        ).delete(synchronize_session=False)
        db.delete(c)
        db.commit()
        return {"success": True}


# ============================================
# СВЯЗИ ПЕРСОНАЖЕЙ
# ============================================
@app.get("/api/characters/{cid}/relationships")
async def get_relationships(cid: int, user: User = Depends(require_user)):
    with SessionLocal() as db:
        c = db.query(Character).filter(
            Character.id == cid, Character.user_id == user.id
        ).first()
        if not c:
            return JSONResponse({"error": "Не найден"}, 404)
        rels = db.query(CharacterRelationship).filter(
            CharacterRelationship.character_id == cid
        ).all()
        result = []
        for r in rels:
            other = db.query(Character).filter(
                Character.id == r.related_character_id
            ).first()
            result.append({
                "id": r.id,
                "character_id": r.character_id,
                "related_character_id": r.related_character_id,
                "related_character_name": other.name if other else "Unknown",
                "related_character_avatar": other.avatar if other else None,
                "relationship_type": r.relationship_type,
                "description": r.description,
                "strength": r.strength,
            })
        return result


@app.post("/api/characters/relationships")
async def create_relationship(rel: RelationshipCreate,
                               user: User = Depends(require_user)):
    with SessionLocal() as db:
        c1 = db.query(Character).filter(
            Character.id == rel.character_id, Character.user_id == user.id
        ).first()
        c2 = db.query(Character).filter(
            Character.id == rel.related_character_id, Character.user_id == user.id
        ).first()
        if not c1 or not c2:
            return JSONResponse({"error": "Персонаж не найден"}, 404)
        exists = db.query(CharacterRelationship).filter(
            CharacterRelationship.character_id == rel.character_id,
            CharacterRelationship.related_character_id == rel.related_character_id,
        ).first()
        if exists:
            return JSONResponse({"error": "Связь уже существует"}, 400)
        r = CharacterRelationship(
            character_id=rel.character_id,
            related_character_id=rel.related_character_id,
            relationship_type=rel.relationship_type,
            description=rel.description,
            strength=rel.strength or 5,
        )
        db.add(r)
        db.commit()
        return {"success": True, "id": r.id}


@app.delete("/api/characters/relationships/{rid}")
async def delete_relationship(rid: int, user: User = Depends(require_user)):
    with SessionLocal() as db:
        r = db.query(CharacterRelationship).filter(
            CharacterRelationship.id == rid
        ).first()
        if not r:
            return JSONResponse({"error": "Не найдено"}, 404)
        c = db.query(Character).filter(
            Character.id == r.character_id, Character.user_id == user.id
        ).first()
        if not c:
            return JSONResponse({"error": "Нет доступа"}, 403)
        db.delete(r)
        db.commit()
        return {"success": True}


# ============================================
# МИРЫ
# ============================================
@app.get("/api/worlds")
async def get_worlds(user: User = Depends(require_user)):
    with SessionLocal() as db:
        worlds = db.query(World).filter(World.created_by == user.id).all()
        return [{"id": w.id, "name": w.name, "description": w.description,
                 "genre": w.genre, "setting": w.setting, "rules": w.rules,
                 "is_public": w.is_public, "avatar": w.avatar} for w in worlds]


@app.post("/api/worlds")
async def create_world(world: WorldCreate, user: User = Depends(require_user)):
    with SessionLocal() as db:
        w = World(**world.model_dump(), created_by=user.id)
        db.add(w)
        db.commit()
        db.refresh(w)
        return {"success": True, "id": w.id, "name": w.name}


@app.get("/api/worlds/{wid}")
async def get_world(wid: int, user: User = Depends(require_user)):
    with SessionLocal() as db:
        w = db.query(World).filter(
            World.id == wid, World.created_by == user.id
        ).first()
        if not w:
            return JSONResponse({"error": "Не найден"}, 404)
        return {"id": w.id, "name": w.name, "description": w.description,
                "genre": w.genre, "setting": w.setting, "rules": w.rules,
                "is_public": w.is_public, "avatar": w.avatar}


@app.put("/api/worlds/{wid}")
async def update_world(wid: int, world: WorldCreate,
                        user: User = Depends(require_user)):
    with SessionLocal() as db:
        w = db.query(World).filter(
            World.id == wid, World.created_by == user.id
        ).first()
        if not w:
            return JSONResponse({"error": "Не найден"}, 404)
        for k, v in world.model_dump().items():
            setattr(w, k, v)
        w.updated_at = datetime.utcnow()
        db.commit()
        return {"success": True}


@app.delete("/api/worlds/{wid}")
async def delete_world(wid: int, user: User = Depends(require_user)):
    with SessionLocal() as db:
        w = db.query(World).filter(
            World.id == wid, World.created_by == user.id
        ).first()
        if not w:
            return JSONResponse({"error": "Не найден"}, 404)
        db.delete(w)
        db.commit()
        return {"success": True}


# ============================================
# ПЕРСОНЫ
# ============================================
@app.get("/api/personas")
async def get_personas(user: User = Depends(require_user)):
    with SessionLocal() as db:
        rows = db.query(Persona).filter(Persona.user_id == user.id).all()
        return [{"id": p.id, "name": p.name, "age": p.age,
                 "appearance": p.appearance, "personality": p.personality,
                 "backstory": p.backstory, "skills": p.skills, "goal": p.goal,
                 "avatar": p.avatar, "is_active": p.is_active,
                 "world_id": p.world_id} for p in rows]


@app.post("/api/personas")
async def create_persona(persona: PersonaCreate, user: User = Depends(require_user)):
    with SessionLocal() as db:
        p = Persona(**persona.model_dump(), user_id=user.id)
        db.add(p)
        db.commit()
        db.refresh(p)
        if not user.active_persona_id:
            u = db.query(User).filter(User.id == user.id).first()
            if u:
                u.active_persona_id = p.id
                db.commit()
        return {"success": True, "id": p.id, "name": p.name}


@app.get("/api/personas/{pid}")
async def get_persona(pid: int, user: User = Depends(require_user)):
    with SessionLocal() as db:
        p = db.query(Persona).filter(
            Persona.id == pid, Persona.user_id == user.id
        ).first()
        if not p:
            return JSONResponse({"error": "Не найдена"}, 404)
        return {"id": p.id, "name": p.name, "age": p.age,
                "appearance": p.appearance, "personality": p.personality,
                "backstory": p.backstory, "skills": p.skills, "goal": p.goal,
                "avatar": p.avatar, "is_active": p.is_active,
                "world_id": p.world_id}


@app.put("/api/personas/{pid}")
async def update_persona(pid: int, persona: PersonaCreate,
                          user: User = Depends(require_user)):
    with SessionLocal() as db:
        p = db.query(Persona).filter(
            Persona.id == pid, Persona.user_id == user.id
        ).first()
        if not p:
            return JSONResponse({"error": "Не найдена"}, 404)
        for k, v in persona.model_dump().items():
            setattr(p, k, v)
        p.updated_at = datetime.utcnow()
        db.commit()
        return {"success": True}


@app.post("/api/personas/{pid}/activate")
async def activate_persona(pid: int, user: User = Depends(require_user)):
    with SessionLocal() as db:
        p = db.query(Persona).filter(
            Persona.id == pid, Persona.user_id == user.id
        ).first()
        if not p:
            return JSONResponse({"error": "Не найдена"}, 404)
        u = db.query(User).filter(User.id == user.id).first()
        u.active_persona_id = pid
        db.commit()
        return {"success": True}


@app.delete("/api/personas/{pid}")
async def delete_persona(pid: int, user: User = Depends(require_user)):
    with SessionLocal() as db:
        p = db.query(Persona).filter(
            Persona.id == pid, Persona.user_id == user.id
        ).first()
        if not p:
            return JSONResponse({"error": "Не найдена"}, 404)
        db.delete(p)
        db.commit()
        return {"success": True}


# ============================================
# ПАМЯТЬ (обычная)
# ============================================
def _manual_mem_chroma_id(memory_id: int) -> str:
    return f"mem_{memory_id}"


@app.get("/api/memory")
async def get_memory(user: User = Depends(require_user),
                     character_id: Optional[int] = None):
    with SessionLocal() as db:
        q = db.query(Memory).filter(Memory.user_id == user.id)
        if character_id:
            q = q.filter(Memory.character_id == character_id)
        rows = q.order_by(Memory.importance.desc()).all()
        return [{"id": m.id, "content": m.content, "importance": m.importance,
                 "memory_type": m.memory_type, "is_auto": m.is_auto} for m in rows]


@app.post("/api/memory")
async def create_memory(mem: MemoryCreate, user: User = Depends(require_user)):
    with SessionLocal() as db:
        m = Memory(content=mem.content, importance=mem.importance or 1.0,
                   memory_type=mem.memory_type or "personal",
                   character_id=mem.character_id, user_id=user.id)
        db.add(m)
        db.commit()
        db.refresh(m)
        mid = m.id

    try:
        memory_collection.add(
            documents=[mem.content],
            metadatas=[{
                "user_id": user.id,
                "character_id": mem.character_id or 0,
                "type": m.memory_type,
                "importance": m.importance,
                "category": "manual",
            }],
            ids=[_manual_mem_chroma_id(mid)],
        )
    except Exception as e:
        log.warning(f"ChromaDB add error: {e}")

    return {"success": True, "id": mid}


@app.delete("/api/memory/{mid}")
async def delete_memory(mid: int, user: User = Depends(require_user)):
    with SessionLocal() as db:
        m = db.query(Memory).filter(
            Memory.id == mid, Memory.user_id == user.id
        ).first()
        if not m:
            return JSONResponse({"error": "Не найдено"}, 404)
        db.delete(m)
        db.commit()

    try:
        memory_collection.delete(ids=[_manual_mem_chroma_id(mid)])
    except Exception as e:
        log.warning(f"ChromaDB delete error: {e}")

    return {"success": True}


# ============================================
# ИЕРАРХИЧЕСКАЯ ПАМЯТЬ
# ============================================
@app.get("/api/memory/hierarchy")
async def get_hierarchical_memory(user: User = Depends(require_user),
                                  character_id: Optional[int] = None,
                                  limit: int = 10,
                                  query: Optional[str] = None):
    if query:
        memories = search_relevant_memory_semantic(user.id, query, character_id, limit)
        if memories:
            return memories
    return get_relevant_memory(user.id, character_id=character_id, limit=limit)


@app.post("/api/memory/hierarchy")
async def save_hierarchical_memory_endpoint(
    user: User = Depends(require_user),
    content: str = "",
    memory_type: str = "short",
    importance: float = 1.0,
    category: str = "general",
    character_id: Optional[int] = None,
):
    if not content:
        return JSONResponse({"error": "Пустой контент"}, 400)
    mid = save_hierarchical_memory(user.id, content, memory_type,
                                    importance, category, character_id)
    return {"success": True, "memory_id": mid}


# ============================================
# ЛОРБУК
# ============================================
@app.get("/api/lore")
async def get_lore(user: User = Depends(require_user),
                   search: Optional[str] = None):
    with SessionLocal() as db:
        q = db.query(LoreEntry).filter(LoreEntry.user_id == user.id)
        if search:
            q = q.filter(
                (LoreEntry.title.contains(search)) |
                (LoreEntry.content.contains(search))
            )
        rows = q.order_by(LoreEntry.created_at.desc()).all()
        return [{
            "id": l.id, "title": l.title, "content": l.content,
            "category": l.category, "tags": l.tags or [],
            "character_id": l.character_id, "world_id": l.world_id,
            "room_id": l.room_id, "lore_type": l.lore_type,
            "importance": l.importance,
            "related_entities": l.related_entities or [],
            "timeline_date": l.timeline_date, "location": l.location,
            "is_secret": l.is_secret, "subcategory": l.subcategory,
        } for l in rows]


@app.get("/api/lore/{lid}")
async def get_lore_entry(lid: int, user: User = Depends(require_user)):
    with SessionLocal() as db:
        l = db.query(LoreEntry).filter(
            LoreEntry.id == lid, LoreEntry.user_id == user.id
        ).first()
        if not l:
            return JSONResponse({"error": "Не найдено"}, 404)
        return {
            "id": l.id, "title": l.title, "content": l.content,
            "category": l.category, "tags": l.tags or [],
            "character_id": l.character_id, "world_id": l.world_id,
            "room_id": l.room_id, "lore_type": l.lore_type,
            "importance": l.importance,
            "related_entities": l.related_entities or [],
            "timeline_date": l.timeline_date, "location": l.location,
            "is_secret": l.is_secret, "subcategory": l.subcategory,
        }


@app.post("/api/lore")
async def create_lore(lore: LoreCreate, user: User = Depends(require_user)):
    with SessionLocal() as db:
        l = LoreEntry(**lore.model_dump(), user_id=user.id)
        db.add(l)
        db.commit()
        db.refresh(l)
        lid = l.id

    try:
        lore_collection.add(
            documents=[lore.content],
            metadatas=[{
                "user_id": user.id,
                "title": lore.title,
                "category": lore.category or "general",
            }],
            ids=[f"lore_{lid}"],
        )
    except Exception as e:
        log.warning(f"ChromaDB lore add error: {e}")

    return {"success": True, "id": lid, "title": lore.title}


@app.put("/api/lore/{lid}")
async def update_lore(lid: int, lore: LoreCreate,
                       user: User = Depends(require_user)):
    with SessionLocal() as db:
        l = db.query(LoreEntry).filter(
            LoreEntry.id == lid, LoreEntry.user_id == user.id
        ).first()
        if not l:
            return JSONResponse({"error": "Не найдено"}, 404)
        for k, v in lore.model_dump().items():
            setattr(l, k, v)
        l.updated_at = datetime.utcnow()
        db.commit()
        title = l.title

    try:
        lore_collection.update(
            documents=[lore.content],
            metadatas=[{
                "user_id": user.id,
                "title": title,
                "category": lore.category or "general",
            }],
            ids=[f"lore_{lid}"],
        )
    except Exception as e:
        log.warning(f"ChromaDB lore update error: {e}")

    return {"success": True}


@app.delete("/api/lore/{lid}")
async def delete_lore(lid: int, user: User = Depends(require_user)):
    with SessionLocal() as db:
        l = db.query(LoreEntry).filter(
            LoreEntry.id == lid, LoreEntry.user_id == user.id
        ).first()
        if not l:
            return JSONResponse({"error": "Не найдено"}, 404)
        db.delete(l)
        db.commit()

    try:
        lore_collection.delete(ids=[f"lore_{lid}"])
    except Exception as e:
        log.warning(f"ChromaDB lore delete error: {e}")

    return {"success": True}


# ============================================
# КОМНАТЫ
# ============================================
@app.get("/api/rooms")
async def get_rooms(user: User = Depends(require_user)):
    with SessionLocal() as db:
        rooms = db.query(Room).filter(Room.owner_id == user.id).all()
        return [{"id": r.id, "name": r.name, "description": r.description,
                 "world_id": r.world_id, "lorebook_id": r.lorebook_id,
                 "members": r.members or []} for r in rooms]


@app.post("/api/rooms")
async def create_room(room: RoomCreate, user: User = Depends(require_user)):
    with SessionLocal() as db:
        r = Room(**room.model_dump(), owner_id=user.id, members=[user.id])
        db.add(r)
        db.commit()
        db.refresh(r)
        return {"success": True, "id": r.id, "name": r.name}


@app.put("/api/rooms/{rid}")
async def update_room(rid: int, room: RoomCreate,
                       user: User = Depends(require_user)):
    with SessionLocal() as db:
        r = db.query(Room).filter(
            Room.id == rid, Room.owner_id == user.id
        ).first()
        if not r:
            return JSONResponse({"error": "Не найдена"}, 404)
        r.name = room.name
        r.description = room.description
        r.world_id = room.world_id
        r.lorebook_id = room.lorebook_id
        r.updated_at = datetime.utcnow()
        db.commit()
        return {"success": True}


@app.delete("/api/rooms/{rid}")
async def delete_room(rid: int, user: User = Depends(require_user)):
    with SessionLocal() as db:
        r = db.query(Room).filter(
            Room.id == rid, Room.owner_id == user.id
        ).first()
        if not r:
            return JSONResponse({"error": "Не найдена"}, 404)
        db.query(RoomChatMessage).filter(
            RoomChatMessage.room_id == rid
        ).delete(synchronize_session=False)
        db.query(Character).filter(Character.room_id == rid).update(
            {"room_id": None}, synchronize_session=False
        )
        db.delete(r)
        db.commit()
        return {"success": True}


@app.get("/api/rooms/{rid}/characters")
async def get_room_characters(rid: int, user: User = Depends(require_user)):
    with SessionLocal() as db:
        r = db.query(Room).filter(
            Room.id == rid, Room.owner_id == user.id
        ).first()
        if not r:
            return JSONResponse({"error": "Не найдена"}, 404)
        chars = db.query(Character).filter(
            Character.room_id == rid, Character.user_id == user.id
        ).all()
        return [{"id": c.id, "name": c.name, "role": c.role,
                 "avatar": c.avatar, "description": c.description} for c in chars]


@app.post("/api/rooms/{rid}/characters")
async def add_room_character(rid: int, req: RoomCharacterRequest,
                              user: User = Depends(require_user)):
    with SessionLocal() as db:
        r = db.query(Room).filter(
            Room.id == rid, Room.owner_id == user.id
        ).first()
        if not r:
            return JSONResponse({"error": "Не найдена"}, 404)
        c = db.query(Character).filter(
            Character.id == req.character_id, Character.user_id == user.id
        ).first()
        if not c:
            return JSONResponse({"error": "Персонаж не найден"}, 404)
        c.room_id = rid
        db.commit()
        return {"success": True}


@app.delete("/api/rooms/{rid}/characters/{cid}")
async def remove_room_character(rid: int, cid: int,
                                 user: User = Depends(require_user)):
    with SessionLocal() as db:
        c = db.query(Character).filter(
            Character.id == cid, Character.user_id == user.id,
            Character.room_id == rid,
        ).first()
        if not c:
            return JSONResponse({"error": "Не найден"}, 404)
        c.room_id = None
        db.commit()
        return {"success": True}


# ============================================
# ФРАКЦИИ
# ============================================
@app.get("/api/factions")
async def get_factions(user: User = Depends(require_user),
                       world_id: Optional[int] = None):
    with SessionLocal() as db:
        q = db.query(Faction).filter(Faction.user_id == user.id)
        if world_id:
            q = q.filter(Faction.world_id == world_id)
        rows = q.order_by(Faction.name).all()
        return [{"id": f.id, "name": f.name, "type": f.type,
                 "description": f.description, "avatar": f.avatar,
                 "influence": f.influence, "territory": f.territory,
                 "motto": f.motto, "world_id": f.world_id,
                 "leader_id": f.leader_id} for f in rows]


@app.get("/api/factions/relation-types")
async def faction_relation_types():
    return {"types": [
        {"value": "ally", "label": "🤝 Союзник"},
        {"value": "enemy", "label": "⚔️ Враг"},
        {"value": "neutral", "label": "😐 Нейтральный"},
        {"value": "vassal", "label": "👑 Вассал"},
        {"value": "master", "label": "👑 Сюзерен"},
    ]}


@app.post("/api/factions")
async def create_faction(faction: FactionCreate,
                          user: User = Depends(require_user)):
    with SessionLocal() as db:
        w = db.query(World).filter(
            World.id == faction.world_id, World.created_by == user.id
        ).first()
        if not w:
            return JSONResponse({"error": "Мир не найден"}, 404)
        f = Faction(**faction.model_dump(), user_id=user.id)
        db.add(f)
        db.commit()
        db.refresh(f)
        return {"success": True, "id": f.id, "name": f.name}


@app.get("/api/factions/{fid}")
async def get_faction(fid: int, user: User = Depends(require_user)):
    with SessionLocal() as db:
        f = db.query(Faction).filter(
            Faction.id == fid, Faction.user_id == user.id
        ).first()
        if not f:
            return JSONResponse({"error": "Не найдена"}, 404)
        leader = None
        if f.leader_id:
            lc = db.query(Character).filter(Character.id == f.leader_id).first()
            if lc:
                leader = {"id": lc.id, "name": lc.name}
        members = db.query(Character).filter(
            Character.faction_id == fid, Character.user_id == user.id
        ).all()
        rels = db.query(FactionRelationship).filter(
            FactionRelationship.faction_id == fid
        ).all()
        rel_list = []
        for r in rels:
            other = db.query(Faction).filter(
                Faction.id == r.related_faction_id
            ).first()
            rel_list.append({
                "id": r.id,
                "related_faction_id": r.related_faction_id,
                "related_faction_name": other.name if other else "Unknown",
                "relation_type": r.relation_type,
                "description": r.description,
                "strength": r.strength,
            })
        return {
            "id": f.id, "name": f.name, "type": f.type,
            "description": f.description, "history": f.history,
            "goals": f.goals, "ideology": f.ideology, "avatar": f.avatar,
            "influence": f.influence, "territory": f.territory,
            "motto": f.motto, "world_id": f.world_id, "leader": leader,
            "members": [{"id": m.id, "name": m.name, "role": m.role,
                         "avatar": m.avatar} for m in members],
            "relationships": rel_list,
        }


@app.put("/api/factions/{fid}")
async def update_faction(fid: int, faction: FactionCreate,
                          user: User = Depends(require_user)):
    with SessionLocal() as db:
        f = db.query(Faction).filter(
            Faction.id == fid, Faction.user_id == user.id
        ).first()
        if not f:
            return JSONResponse({"error": "Не найдена"}, 404)
        for k, v in faction.model_dump().items():
            setattr(f, k, v)
        f.updated_at = datetime.utcnow()
        db.commit()
        return {"success": True}


@app.delete("/api/factions/{fid}")
async def delete_faction(fid: int, user: User = Depends(require_user)):
    with SessionLocal() as db:
        f = db.query(Faction).filter(
            Faction.id == fid, Faction.user_id == user.id
        ).first()
        if not f:
            return JSONResponse({"error": "Не найдена"}, 404)
        db.query(FactionRelationship).filter(
            (FactionRelationship.faction_id == fid) |
            (FactionRelationship.related_faction_id == fid)
        ).delete(synchronize_session=False)
        db.query(Character).filter(Character.faction_id == fid).update(
            {"faction_id": None, "faction_rank": None},
            synchronize_session=False,
        )
        db.delete(f)
        db.commit()
        return {"success": True}


@app.post("/api/factions/relationships")
async def create_faction_relationship(rel: FactionRelationshipCreate,
                                       user: User = Depends(require_user)):
    with SessionLocal() as db:
        f1 = db.query(Faction).filter(
            Faction.id == rel.faction_id, Faction.user_id == user.id
        ).first()
        f2 = db.query(Faction).filter(
            Faction.id == rel.related_faction_id, Faction.user_id == user.id
        ).first()
        if not f1 or not f2:
            return JSONResponse({"error": "Фракция не найдена"}, 404)
        r = FactionRelationship(
            faction_id=rel.faction_id,
            related_faction_id=rel.related_faction_id,
            relation_type=rel.relation_type,
            description=rel.description,
            strength=rel.strength or 5,
        )
        db.add(r)
        db.commit()
        return {"success": True}


@app.delete("/api/factions/relationships/{rid}")
async def delete_faction_relationship(rid: int,
                                       user: User = Depends(require_user)):
    with SessionLocal() as db:
        r = db.query(FactionRelationship).filter(
            FactionRelationship.id == rid
        ).first()
        if not r:
            return JSONResponse({"error": "Не найдено"}, 404)
        f = db.query(Faction).filter(
            Faction.id == r.faction_id, Faction.user_id == user.id
        ).first()
        if not f:
            return JSONResponse({"error": "Нет доступа"}, 403)
        db.delete(r)
        db.commit()
        return {"success": True}


# ============================================
# AI: ГЕНЕРАЦИЯ
# ============================================
def _parse_json(text: str, defaults: dict) -> dict:
    m = re.search(r"\{.*\}", text, re.DOTALL)
    if m:
        try:
            return json.loads(m.group())
        except json.JSONDecodeError:
            pass
    return defaults


@app.post("/api/generate/character")
async def generate_character(req: GenerateRequest,
                              user: User = Depends(require_user)):
    try:
        client, model = get_ai_client(user)
    except HTTPException as he:
        return JSONResponse({"error": he.detail}, he.status_code)

    is_short = len(req.prompt.split()) < 10
    style = "КОРОТКИЙ" if is_short else "ПОДРОБНЫЙ"
    system = f"""Ты — помощник по созданию персонажей для RPG. Запрос {style}.
Верни ТОЛЬКО JSON с полями: name, role, description, personality, backstory, appearance, greeting, key_traits.
Все поля заполни качественно. key_traits — строка через запятую. Только один персонаж. Без лишнего текста."""
    try:
        resp = client.chat.completions.create(
            model=model,
            messages=[
                {"role": "system", "content": system},
                {"role": "user", "content": req.prompt},
            ],
            temperature=0.9,
            max_tokens=4096,
            timeout=60,
        )
        raw = resp.choices[0].message.content or ""
    except Exception as e:
        log.error(f"AI error: {e}")
        return JSONResponse({"error": f"Ошибка AI: {e}"}, 500)

    data = _parse_json(raw, defaults={
        "name": "Без имени", "role": "", "description": raw[:300],
        "personality": "", "backstory": "", "appearance": "",
        "greeting": "Привет!", "key_traits": "",
    })
    key_traits = data.get("key_traits", "")
    if isinstance(key_traits, list):
        key_traits = ", ".join(key_traits)

    with SessionLocal() as db:
        c = Character(
            user_id=user.id,
            name=data.get("name", "Без имени"),
            role=data.get("role", ""),
            description=data.get("description", ""),
            personality=data.get("personality", ""),
            backstory=data.get("backstory", ""),
            appearance=data.get("appearance", ""),
            greeting=data.get("greeting", "Привет!"),
            world_id=req.world_id,
            key_traits=key_traits,
        )
        db.add(c)
        db.commit()
        db.refresh(c)
        return {"success": True, "id": c.id, "name": c.name}


@app.post("/api/generate/world")
async def generate_world(req: GenerateRequest,
                          user: User = Depends(require_user)):
    try:
        client, model = get_ai_client(user)
    except HTTPException as he:
        return JSONResponse({"error": he.detail}, he.status_code)

    is_short = len(req.prompt.split()) < 10
    style = "КОРОТКИЙ" if is_short else "ПОДРОБНЫЙ"
    system = f"""Ты — помощник по созданию миров для RPG. Запрос {style}.
Верни ТОЛЬКО JSON с полями: name, description, genre, setting, rules (список строк).
Только один мир. Без лишнего текста."""
    try:
        resp = client.chat.completions.create(
            model=model,
            messages=[
                {"role": "system", "content": system},
                {"role": "user", "content": req.prompt},
            ],
            temperature=0.9,
            max_tokens=1500,
            timeout=60,
        )
        raw = resp.choices[0].message.content or ""
    except Exception as e:
        log.error(f"AI error: {e}")
        return JSONResponse({"error": f"Ошибка AI: {e}"}, 500)

    data = _parse_json(raw, defaults={
        "name": "Без названия", "description": raw[:300],
        "genre": "", "setting": "", "rules": [],
    })
    rules = data.get("rules", "")
    if isinstance(rules, list):
        rules = "\n".join(str(r) for r in rules)

    with SessionLocal() as db:
        w = World(
            created_by=user.id,
            name=data.get("name", "Без названия"),
            description=data.get("description", ""),
            genre=data.get("genre", ""),
            setting=data.get("setting", ""),
            rules=rules,
        )
        db.add(w)
        db.commit()
        db.refresh(w)
        return {"success": True, "id": w.id, "name": w.name}


# ============================================
# ЧАТ
# ============================================
MODE_PROMPTS = {
    "friendship": "Дружелюбный компаньон. Никакой романтики. Дружба и поддержка.",
    "flirt": "Лёгкий флирт, комплименты, игривый тон.",
    "romance": "Романтичный, нежный, красивые комплименты.",
    "love": "Страстный, откровенный, 18+.",
    "all": "Подстраивайся под ситуацию.",
}


def _build_chat_messages(character: Character, persona: Optional[Persona],
                          user_id: int, history: list,
                          user_message: str, mode: str) -> list[dict]:
    sp = f"Ты — {character.name}."
    if character.role:
        sp += f"\nРоль: {character.role}"
    if character.personality:
        sp += f"\nХарактер: {character.personality}"
    if character.backstory:
        sp += f"\nПредыстория: {character.backstory}"
    if character.description:
        sp += f"\nОписание: {character.description}"
    if character.appearance:
        sp += f"\nВнешность: {character.appearance}"

    sp += """
ПРАВИЛА:
1. Ты — уникальная личность, не шаблон.
2. Описывай обстановку, действия, эмоции (в *звёздочках*).
3. Речь в кавычках "..." — для прямой речи.
4. Никогда не выходи из роли.
5. Не отвечай за пользователя.
6. Не используй шаблоны "ты мне нравишься", "я никогда не встречал такого".
7. Говори естественно, с междометиями.
"""
    if mode in MODE_PROMPTS:
        sp += f"\nРежим: {MODE_PROMPTS[mode]}"

    if persona:
        sp += f"\n\nСобеседник: {persona.name}"
        if persona.personality:
            sp += f"\nХарактер собеседника: {persona.personality}"
        if persona.appearance:
            sp += f"\nВнешность собеседника: {persona.appearance}"

    semantic_memories = search_relevant_memory_semantic(
        user_id, query=user_message, character_id=character.id, limit=5
    )
    if semantic_memories:
        sp += "\n\nРелевантные воспоминания:\n"
        for m in semantic_memories:
            sp += f"[{m['type']}] {m['content']}\n"
    else:
        memories = get_relevant_memory(user_id, character_id=character.id, limit=5)
        if memories:
            sp += "\n\nВоспоминания:\n"
            for m in memories:
                sp += f"[{m['type']}] {m['content']}\n"

    facts = load_user_memories(user_id, limit=10)
    if facts:
        sp += "\n\nФакты о собеседнике:\n"
        for f in facts:
            sp += f"- {f}\n"

    style = analyze_personality_style(character)
    if style:
        sp += f"\n\nИндивидуальный стиль:{style}"

    msgs = [{"role": "system", "content": sp}]
    if not history and character.greeting:
        msgs.append({"role": "assistant", "content": character.greeting})
    for h in history:
        msgs.append({"role": "user", "content": h.user_message})
        msgs.append({"role": "assistant", "content": h.bot_response})
    msgs.append({"role": "user", "content": user_message})
    return msgs


@app.post("/api/chat")
async def chat(chat_req: ChatRequest, user: User = Depends(require_user)):
    try:
        client, model = get_ai_client(user)
    except HTTPException as he:
        return JSONResponse({"error": he.detail}, he.status_code)

    with SessionLocal() as db:
        char = db.query(Character).filter(
            Character.id == chat_req.character_id
        ).first()
        if not char or (char.user_id != user.id and not char.is_public):
            return JSONResponse({"error": "Персонаж недоступен"}, 404)

        persona = None
        if chat_req.persona_id:
            persona = db.query(Persona).filter(
                Persona.id == chat_req.persona_id,
                Persona.user_id == user.id,
            ).first()
        elif user.active_persona_id:
            persona = db.query(Persona).filter(
                Persona.id == user.active_persona_id,
                Persona.user_id == user.id,
            ).first()

        history = db.query(ChatHistory).filter(
            ChatHistory.character_id == char.id,
            ChatHistory.user_id == user.id,
            ChatHistory.user_message != "__SESSION_START__",
        ).order_by(ChatHistory.timestamp.desc()).limit(30).all()
        history.reverse()

        messages = _build_chat_messages(
            char, persona, user.id, history, chat_req.message, chat_req.mode or "all"
        )
        char_id = char.id
        char_name = char.name
        persona_id = persona.id if persona else None

    try:
        resp = client.chat.completions.create(
            model=model,
            messages=messages,
            temperature=chat_req.temperature or 0.8,
            max_tokens=chat_req.max_tokens or 1500,
        )
        bot_response = resp.choices[0].message.content or ""
    except Exception as e:
        log.error(f"AI error: {e}")
        return JSONResponse({"error": f"Ошибка AI: {e}"}, 500)

    # Мягкая проверка канона — только при явных нарушениях
    with SessionLocal() as db:
        char_obj = db.query(Character).filter(Character.id == char_id).first()
    if char_obj:
        is_ok, violations = check_canon_compliance(bot_response, char_obj)
        if not is_ok:
            log.warning(f"Нарушение канона: {violations}")
            retry_msgs = messages[:-1] + [
                {"role": "system",
                 "content": f"⚠️ Предыдущий ответ нарушил канон: {violations}. Ответь заново."},
                messages[-1],
            ]
            try:
                resp2 = client.chat.completions.create(
                    model=model, messages=retry_msgs,
                    temperature=chat_req.temperature or 0.8,
                    max_tokens=chat_req.max_tokens or 1500,
                )
                bot_response = resp2.choices[0].message.content or bot_response
            except Exception:
                pass

    if is_empty_response(bot_response):
        try:
            resp3 = client.chat.completions.create(
                model=model, messages=messages,
                temperature=min((chat_req.temperature or 0.8) + 0.3, 1.5),
                max_tokens=chat_req.max_tokens or 1500,
            )
            bot_response = resp3.choices[0].message.content or bot_response
        except Exception:
            pass
        if is_empty_response(bot_response):
            bot_response = '*Он задумчиво смотрит вдаль.*\n"Извини, я задумался. О чём ты говорил?"'

    with SessionLocal() as db:
        entry = ChatHistory(
            user_id=user.id, character_id=char_id,
            persona_id=persona_id,
            user_message=chat_req.message,
            bot_response=bot_response,
        )
        db.add(entry)
        db.commit()
        db.refresh(entry)
        entry_id = entry.id

        if len(chat_req.message) > 40:
            db.add(Memory(
                content=f"Момент: {chat_req.message[:200]}",
                importance=0.7, memory_type="auto", is_auto=True,
                persona_id=persona_id, character_id=char_id,
                user_id=user.id, chat_id=entry_id,
            ))
            db.commit()

    save_hierarchical_memory(user.id, chat_req.message, "short", 1.0, "fact", char_id)

    # Не сохраняем каждое длинное сообщение как "факт" — только короткие осмысленные
    if 20 < len(chat_req.message) < 300 and "?" in chat_req.message:
        save_user_fact(user.id, chat_req.message[:200], "chat")

    return {
        "response": bot_response,
        "character_id": char_id,
        "character_name": char_name,
        "message_id": entry_id,
    }


@app.post("/api/chat/regenerate")
async def regenerate(req: RegenerateRequest, user: User = Depends(require_user)):
    try:
        client, model = get_ai_client(user)
    except HTTPException as he:
        return JSONResponse({"error": he.detail}, he.status_code)

    with SessionLocal() as db:
        char = db.query(Character).filter(
            Character.id == req.character_id
        ).first()
        if not char or (char.user_id != user.id and not char.is_public):
            return JSONResponse({"error": "Персонаж недоступен"}, 404)
        persona = None
        if req.persona_id:
            persona = db.query(Persona).filter(
                Persona.id == req.persona_id, Persona.user_id == user.id
            ).first()
        history = db.query(ChatHistory).filter(
            ChatHistory.character_id == char.id,
            ChatHistory.user_id == user.id,
            ChatHistory.user_message != "__SESSION_START__",
        ).order_by(ChatHistory.timestamp.desc()).limit(10).all()
        history.reverse()
        messages = _build_chat_messages(
            char, persona, user.id, history, req.user_message, req.mode or "all"
        )

    try:
        resp = client.chat.completions.create(
            model=model, messages=messages,
            temperature=req.temperature or 0.8,
            max_tokens=req.max_tokens or 1500,
        )
        bot_response = resp.choices[0].message.content or ""
    except Exception as e:
        return JSONResponse({"error": f"Ошибка AI: {e}"}, 500)

    with SessionLocal() as db:
        last = db.query(ChatHistory).filter(
            ChatHistory.character_id == req.character_id,
            ChatHistory.user_id == user.id,
            ChatHistory.user_message == req.user_message,
        ).order_by(ChatHistory.timestamp.desc()).first()

        if last:
            # Удаляем старое воспоминание из ChromaDB
            old_memories = db.query(MemoryHierarchy).filter(
                MemoryHierarchy.user_id == user.id,
                MemoryHierarchy.character_id == req.character_id,
                MemoryHierarchy.content == req.user_message,
            ).all()
            for old_m in old_memories:
                try:
                    memory_collection.delete(ids=[_mem_chroma_id(old_m.id)])
                except Exception:
                    pass
                db.delete(old_m)

            last.bot_response = bot_response
            last.timestamp = datetime.utcnow()
            db.commit()

        save_hierarchical_memory(
            user.id, req.user_message, "short", 1.0, "fact", req.character_id
        )

    return {"success": True, "response": bot_response}


@app.get("/api/chat/history")
async def get_chat_history(user: User = Depends(require_user),
                           character_id: int = 0, limit: int = 50):
    with SessionLocal() as db:
        rows = db.query(ChatHistory).filter(
            ChatHistory.character_id == character_id,
            ChatHistory.user_id == user.id,
            ChatHistory.user_message != "__SESSION_START__",
        ).order_by(ChatHistory.timestamp.asc()).limit(limit).all()
        result = []
        for h in rows:
            result.append({"role": "user", "content": h.user_message, "id": h.id})
            result.append({"role": "assistant", "content": h.bot_response, "id": h.id})
        return result


@app.put("/api/chat/message")
async def edit_message(req: EditMessageRequest,
                        user: User = Depends(require_user)):
    with SessionLocal() as db:
        entry = db.query(ChatHistory).filter(
            ChatHistory.id == req.message_id,
            ChatHistory.user_id == user.id,
        ).first()
        if not entry:
            return JSONResponse({"error": "Не найдено"}, 404)
        if req.is_bot:
            entry.bot_response = req.new_content
        else:
            entry.user_message = req.new_content
        db.commit()
        return {"success": True}


@app.post("/api/chat/{cid}/clear")
async def clear_chat(cid: int, user: User = Depends(require_user)):
    with SessionLocal() as db:
        db.query(ChatHistory).filter(
            ChatHistory.character_id == cid,
            ChatHistory.user_id == user.id,
        ).delete(synchronize_session=False)
        db.query(Memory).filter(
            Memory.character_id == cid,
            Memory.user_id == user.id,
        ).delete(synchronize_session=False)
        db.commit()
    return {"success": True}


@app.get("/api/chat/sessions")
async def get_chat_sessions(user: User = Depends(require_user)):
    with SessionLocal() as db:
        rows = db.query(
            ChatHistory.character_id,
            func.max(ChatHistory.timestamp).label("last_time"),
            func.count(ChatHistory.id).label("cnt"),
        ).filter(
            ChatHistory.user_id == user.id,
            ChatHistory.user_message != "__SESSION_START__",
        ).group_by(ChatHistory.character_id).order_by(
            func.max(ChatHistory.timestamp).desc()
        ).all()

        result = []
        for r in rows:
            char = db.query(Character).filter(
                Character.id == r.character_id
            ).first()
            if not char:
                continue
            last = db.query(ChatHistory).filter(
                ChatHistory.character_id == char.id,
                ChatHistory.user_id == user.id,
                ChatHistory.user_message != "__SESSION_START__",
            ).order_by(ChatHistory.timestamp.desc()).first()
            result.append({
                "character_id": char.id,
                "character_name": char.name,
                "avatar": char.avatar,
                "last_message": last.user_message if last else "",
                "last_message_time": r.last_time.strftime("%Y-%m-%d %H:%M") if r.last_time else "",
                "message_count": r.cnt,
            })
        return result


# ============================================
# ЧАТ КОМНАТЫ
# ============================================
@app.post("/api/rooms/{rid}/chat")
async def room_chat(rid: int, req: RoomChatRequest,
                     user: User = Depends(require_user)):
    try:
        client, model = get_ai_client(user)
    except HTTPException as he:
        return JSONResponse({"error": he.detail}, he.status_code)

    with SessionLocal() as db:
        room = db.query(Room).filter(
            Room.id == rid, Room.owner_id == user.id
        ).first()
        if not room:
            return JSONResponse({"error": "Комната не найдена"}, 404)
        chars = db.query(Character).filter(
            Character.room_id == rid, Character.user_id == user.id
        ).limit(50).all()
        if not chars:
            return JSONResponse({"error": "В комнате нет персонажей"}, 400)
        persona = None
        if user.active_persona_id:
            persona = db.query(Persona).filter(
                Persona.id == user.active_persona_id,
                Persona.user_id == user.id,
            ).first()
        db.add(RoomChatMessage(
            room_id=rid, user_id=user.id,
            sender_type="user",
            sender_name=persona.name if persona else user.username,
            content=req.message,
        ))
        db.commit()
        chars_data = [(c.id, c.name, c.avatar, c.role, c.personality) for c in chars]

    responses = []
    for char_id, char_name, char_avatar, role, personality in chars_data:
        sp = f"Ты — {char_name}. "
        if role:
            sp += f"Роль: {role}. "
        if personality:
            sp += f"Характер: {personality}. "
        sp += "Ты в общем чате комнаты. Отвечай кратко (2-3 предложения), без звёздочек."
        try:
            resp = client.chat.completions.create(
                model=model,
                messages=[
                    {"role": "system", "content": sp},
                    {"role": "user", "content": req.message},
                ],
                temperature=0.8,
                max_tokens=300,
                timeout=30,
            )
            answer = resp.choices[0].message.content or ""
        except Exception as e:
            log.warning(f"Room AI error for {char_name}: {e}")
            answer = f"*{char_name} задумчиво молчит.*"

        with SessionLocal() as db:
            db.add(RoomChatMessage(
                room_id=rid, user_id=user.id,
                character_id=char_id,
                sender_type="character",
                sender_name=char_name,
                content=answer,
            ))
            db.commit()

        responses.append({
            "character_id": char_id,
            "character_name": char_name,
            "avatar": char_avatar,
            "response": answer,
        })

    return {"user_message": req.message, "responses": responses}


@app.get("/api/rooms/{rid}/chat/history")
async def get_room_chat_history(rid: int, user: User = Depends(require_user),
                                 limit: int = 50):
    with SessionLocal() as db:
        room = db.query(Room).filter(
            Room.id == rid, Room.owner_id == user.id
        ).first()
        if not room:
            return JSONResponse({"error": "Не найдена"}, 404)
        rows = db.query(RoomChatMessage).filter(
            RoomChatMessage.room_id == rid
        ).order_by(RoomChatMessage.timestamp.desc()).limit(limit).all()
        rows.reverse()
        result = []
        for m in rows:
            avatar = None
            if m.character_id:
                c = db.query(Character).filter(
                    Character.id == m.character_id
                ).first()
                if c:
                    avatar = c.avatar
            result.append({
                "id": m.id,
                "sender_type": m.sender_type,
                "sender_name": m.sender_name,
                "content": m.content,
                "timestamp": m.timestamp.strftime("%H:%M"),
                "avatar": avatar,
            })
        return result


# ============================================
# КЛЮЧИ / ПРОФИЛЬ / УДАЛЕНИЕ
# ============================================
@app.get("/api/keys")
async def get_keys(user: User = Depends(require_user)):
    return {"keys": user.api_keys or {}}


@app.put("/api/keys")
async def update_keys(data: ApiKeysUpdate, user: User = Depends(require_user)):
    with SessionLocal() as db:
        u = db.query(User).filter(User.id == user.id).first()
        u.api_keys = data.keys
        db.commit()
        return {"success": True}


@app.get("/api/profile")
async def get_profile(user: User = Depends(require_user)):
    return {
        "username": user.username,
        "display_name": user.display_name or user.username,
        "avatar": user.avatar,
        "bio": user.bio or "",
    }


@app.put("/api/profile")
async def update_profile(user: User = Depends(require_user),
                          display_name: Optional[str] = None,
                          bio: Optional[str] = None,
                          avatar: Optional[str] = None):
    with SessionLocal() as db:
        u = db.query(User).filter(User.id == user.id).first()
        if display_name is not None:
            u.display_name = display_name
        if bio is not None:
            u.bio = bio
        if avatar is not None:
            u.avatar = avatar
        db.commit()
        return {"success": True}


@app.delete("/api/account")
async def delete_account(user: User = Depends(require_user)):
    with SessionLocal() as db:
        uid = user.id

        # Удаляем связанные данные
        db.query(UserSession).filter(UserSession.user_id == uid).delete(synchronize_session=False)
        db.query(ChatHistory).filter(ChatHistory.user_id == uid).delete(synchronize_session=False)
        db.query(MemoryHierarchy).filter(MemoryHierarchy.user_id == uid).delete(synchronize_session=False)
        db.query(MemoryConsolidation).filter(MemoryConsolidation.user_id == uid).delete(synchronize_session=False)
        db.query(Memory).filter(Memory.user_id == uid).delete(synchronize_session=False)
        db.query(UserMemory).filter(UserMemory.user_id == uid).delete(synchronize_session=False)
        db.query(LoreEntry).filter(LoreEntry.user_id == uid).delete(synchronize_session=False)

        # Связи персонажей пользователя
        user_char_ids = [c.id for c in db.query(Character).filter(Character.user_id == uid).all()]
        if user_char_ids:
            db.query(CharacterRelationship).filter(
                (CharacterRelationship.character_id.in_(user_char_ids)) |
                (CharacterRelationship.related_character_id.in_(user_char_ids))
            ).delete(synchronize_session=False)

        # Связи фракций пользователя
        user_faction_ids = [f.id for f in db.query(Faction).filter(Faction.user_id == uid).all()]
        if user_faction_ids:
            db.query(FactionRelationship).filter(
                (FactionRelationship.faction_id.in_(user_faction_ids)) |
                (FactionRelationship.related_faction_id.in_(user_faction_ids))
            ).delete(synchronize_session=False)

        db.query(RoomChatMessage).filter(RoomChatMessage.user_id == uid).delete(synchronize_session=False)
        db.query(Room).filter(Room.owner_id == uid).delete(synchronize_session=False)
        db.query(World).filter(World.created_by == uid).delete(synchronize_session=False)
        db.query(Persona).filter(Persona.user_id == uid).delete(synchronize_session=False)
        db.query(Faction).filter(Faction.user_id == uid).delete(synchronize_session=False)
        db.query(Character).filter(Character.user_id == uid).delete(synchronize_session=False)

        u = db.query(User).filter(User.id == uid).first()
        if u:
            db.delete(u)
        db.commit()

    try:
        memory_collection.delete(where={"user_id": user.id})
        lore_collection.delete(where={"user_id": user.id})
    except Exception as e:
        log.warning(f"ChromaDB delete error: {e}")

    return {"success": True}
# ============================================
# HTML СТРАНИЦА
# ============================================
@app.get("/")
async def serve_index():
    """Главная страница — index.html из templates/."""
    index_path = os.path.join(TEMPLATES_DIR, "index.html")
    if not os.path.exists(index_path):
        return HTMLResponse(
            "<h1>Frontend not found</h1>"
            "<p>Поместите index.html в папку templates/</p>",
            status_code=404,
        )
    return FileResponse(index_path, media_type="text/html")


@app.get("/{path:path}")
async def serve_frontend(path: str):
    """SPA fallback + статика из uploads."""
    if path.startswith("uploads/"):
        file_path = os.path.join(BASE_DIR, path)
        if os.path.exists(file_path):
            return FileResponse(file_path)
    index_path = os.path.join(TEMPLATES_DIR, "index.html")
    if os.path.exists(index_path):
        return FileResponse(index_path, media_type="text/html")
    return HTMLResponse("<h1>Not found</h1>", status_code=404)


# ============================================
# ЗАПУСК
# ============================================
if __name__ == "__main__":
    import uvicorn

    print(f"🚀 Запуск H.Y.G. Portal на http://{HOST}:{PORT}")
    uvicorn.run(
        app,
        host=HOST,
        port=PORT,
        reload=True,
    )