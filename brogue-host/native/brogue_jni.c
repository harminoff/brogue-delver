/*
 * JNI binding from the Delver host (doomdelver.brogue.BrogueNative) to
 * Project Broom's brogue-bridge.dll. Brogue CE stays the gameplay authority;
 * this file only forwards calls and copies results out.
 *
 * Built by tools/build-brogue-host.ps1 against BrogueBridge.h (bridge API v24).
 * The int layouts below are mirrored by constants in BrogueNative.java.
 */
#include <jni.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "BrogueBridge.h"

/* The generated name table is sized by Brogue's NUMBER_TILETYPES enum, which lives in
 * Rogue.h; an upper bound is enough here because unused slots stay NULL. */
#define NUMBER_TILETYPES 256
#include "TileTypeNames.generated.h"

enum {
    HEADER_SIZE = 12,
    CELL_STRIDE = 10,
    TURN_SIZE = 13,
    CREATURE_STRIDE = 12,
    ITEM_STRIDE = 14,
    EVENT_STRIDE = 20,
    RESULT_BAD_ARGUMENT = -1
};

/* Brogue's monster catalog, fetched once for names. */
static BrogueBridgeMonsterCatalog *catalog = NULL;

/* Semantic cell bits (int 4 of each cell). */
enum {
    CELL_SOLID = 1 << 0, CELL_WALKABLE = 1 << 1, CELL_BLOCKS_VISION = 1 << 2,
    CELL_DOOR = 1 << 3, CELL_SECRET = 1 << 4, CELL_LIQUID = 1 << 5,
    CELL_DEEP_WATER = 1 << 6, CELL_MUD = 1 << 7, CELL_LAVA = 1 << 8,
    CELL_FIRE = 1 << 9, CELL_GAS = 1 << 10, CELL_CHASM = 1 << 11,
    CELL_BRIDGE = 1 << 12, CELL_STAIRS_UP = 1 << 13, CELL_STAIRS_DOWN = 1 << 14,
    CELL_DISCOVERED = 1 << 15, CELL_VISIBLE = 1 << 16, CELL_MAGIC_MAPPED = 1 << 17
};

/* BrogueBridgeState holds every cell, creature and item; keep one copy off the stack.
 * refresh() fills it; the copy* functions read the last refreshed copy. */
static BrogueBridgeState *snapshot = NULL;
static int snapshotValid = 0;

/* The last action's outcome (about 100 KB with its event list, so on the heap). */
static BrogueBridgeTurnResult *lastTurn = NULL;
static int lastTurnValid = 0;

JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_apiVersion(JNIEnv *env, jclass cls) {
    (void) env; (void) cls;
    return (jint) BROGUE_BRIDGE_API_VERSION;
}

JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_initialize(JNIEnv *env, jclass cls) {
    (void) env; (void) cls;
    return (jint) brogue_bridge_initialize();
}

JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_startGame(JNIEnv *env, jclass cls, jlong seed) {
    (void) env; (void) cls;
    snapshotValid = 0;
    lastTurnValid = 0;
    return (jint) brogue_bridge_start_game((uint64_t) seed);
}

/*
 * One Brogue action. confirmed is how many of Brogue's yes/no questions for this action are
 * already approved: 0 lets the bridge answer no (the question comes back as the turn's prompt),
 * 1 answers the first question yes (e.g. "really step into the chasm?").
 */
JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_performAction(JNIEnv *env, jclass cls, jint action, jint confirmed) {
    BrogueBridgeResult result;
    BrogueBridgeCommand command;
    (void) env; (void) cls;
    if (action < 0 || action >= BROGUE_ACTION_COUNT || confirmed < 0 || confirmed > 255) {
        return RESULT_BAD_ARGUMENT;
    }
    if (lastTurn == NULL) {
        lastTurn = (BrogueBridgeTurnResult *) malloc(sizeof(BrogueBridgeTurnResult));
        if (lastTurn == NULL) {
            return (jint) BROGUE_BRIDGE_INVALID_STATE;
        }
    }
    memset(lastTurn, 0, sizeof(*lastTurn));
    memset(&command, 0, sizeof(command));
    command.apiVersion = BROGUE_BRIDGE_API_VERSION;
    command.type = BROGUE_COMMAND_ACTION;
    command.action = (BrogueBridgeAction) action;
    command.expectedRevision = 0; /* no stale-revision check: there is one driver */
    command.confirmed = (uint8_t) confirmed;
    snapshotValid = 0;
    result = brogue_bridge_perform_command(&command, lastTurn);
    lastTurnValid = 1;
    return (jint) result;
}

/* The kind of question Brogue is paused on (BrogueBridgeInteractionKind; 0 = none). */
JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_pendingInteraction(JNIEnv *env, jclass cls) {
    BrogueBridgeInteraction pending;
    (void) env; (void) cls;
    memset(&pending, 0, sizeof(pending));
    if (brogue_bridge_get_interaction(&pending) != BROGUE_BRIDGE_OK) {
        return 0;
    }
    return (jint) pending.kind;
}

/* The text of the question Brogue is paused on, or null. */
JNIEXPORT jstring JNICALL Java_doomdelver_brogue_BrogueNative_pendingInteractionPrompt(JNIEnv *env, jclass cls) {
    BrogueBridgeInteraction pending;
    char text[BROGUE_BRIDGE_MESSAGE_LENGTH];
    (void) cls;
    memset(&pending, 0, sizeof(pending));
    if (brogue_bridge_get_interaction(&pending) != BROGUE_BRIDGE_OK || pending.kind == BROGUE_INTERACTION_NONE) {
        return NULL;
    }
    memcpy(text, pending.prompt, sizeof(text));
    text[sizeof(text) - 1] = '\0';
    return (*env)->NewStringUTF(env, text);
}

/*
 * Answers the question Brogue is paused on (BrogueBridgeInteractionAnswerKind: yes, no, cancel…)
 * and lets the paused command finish; its outcome replaces the last turn, like an action's.
 */
JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_respond(JNIEnv *env, jclass cls, jint answer) {
    BrogueBridgeInteraction pending;
    BrogueBridgeInteractionResponse response;
    BrogueBridgeResult result;
    (void) env; (void) cls;
    memset(&pending, 0, sizeof(pending));
    result = brogue_bridge_get_interaction(&pending);
    if (result != BROGUE_BRIDGE_OK) {
        return (jint) result;
    }
    if (pending.kind == BROGUE_INTERACTION_NONE) {
        return (jint) BROGUE_BRIDGE_INVALID_STATE;
    }
    if (lastTurn == NULL) {
        lastTurn = (BrogueBridgeTurnResult *) malloc(sizeof(BrogueBridgeTurnResult));
        if (lastTurn == NULL) {
            return (jint) BROGUE_BRIDGE_INVALID_STATE;
        }
    }
    memset(&response, 0, sizeof(response));
    response.apiVersion = BROGUE_BRIDGE_API_VERSION;
    response.token = pending.token;
    response.expectedRevision = pending.revision;
    response.answer = (BrogueBridgeInteractionAnswerKind) answer;
    memset(lastTurn, 0, sizeof(*lastTurn));
    snapshotValid = 0;
    result = brogue_bridge_respond(&response, lastTurn);
    lastTurnValid = 1;
    return (jint) result;
}

/*
 * The last action's outcome: success, accepted, consumed a turn, event count, player before
 * (x, y), player after (x, y, hp, max hp, depth), level-change events, bridge error code.
 */
JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_copyTurn(JNIEnv *env, jclass cls, jintArray out) {
    jint turn[TURN_SIZE];
    uint32_t i, levelChanges = 0, count;
    (void) cls;
    if (!lastTurnValid) {
        return (jint) BROGUE_BRIDGE_INVALID_STATE;
    }
    if (out == NULL || (*env)->GetArrayLength(env, out) < TURN_SIZE) {
        return RESULT_BAD_ARGUMENT;
    }
    count = lastTurn->eventCount < BROGUE_BRIDGE_MAX_EVENTS ? lastTurn->eventCount : BROGUE_BRIDGE_MAX_EVENTS;
    for (i = 0; i < count; i++) {
        if (lastTurn->events[i].type == BROGUE_EVENT_LEVEL_CHANGE_REQUESTED) {
            levelChanges++;
        }
    }
    turn[0] = lastTurn->success;
    turn[1] = lastTurn->actionAccepted;
    turn[2] = lastTurn->consumedTurn;
    turn[3] = (jint) count;
    turn[4] = lastTurn->playerBefore.x;
    turn[5] = lastTurn->playerBefore.y;
    turn[6] = lastTurn->playerAfter.x;
    turn[7] = lastTurn->playerAfter.y;
    turn[8] = lastTurn->playerAfter.hp;
    turn[9] = lastTurn->playerAfter.maxHp;
    turn[10] = lastTurn->playerAfter.depth;
    turn[11] = (jint) levelChanges;
    turn[12] = (jint) lastTurn->errorCode;
    (*env)->SetIntArrayRegion(env, out, 0, TURN_SIZE, turn);
    return (jint) BROGUE_BRIDGE_OK;
}

/* The text of each message event of the last action, in order. */
JNIEXPORT jobjectArray JNICALL Java_doomdelver_brogue_BrogueNative_turnMessages(JNIEnv *env, jclass cls) {
    jclass stringClass;
    jobjectArray messages;
    uint32_t i, count, n = 0;
    (void) cls;
    stringClass = (*env)->FindClass(env, "java/lang/String");
    if (!lastTurnValid) {
        return (*env)->NewObjectArray(env, 0, stringClass, NULL);
    }
    count = lastTurn->eventCount < BROGUE_BRIDGE_MAX_EVENTS ? lastTurn->eventCount : BROGUE_BRIDGE_MAX_EVENTS;
    for (i = 0; i < count; i++) {
        if (lastTurn->events[i].type == BROGUE_EVENT_MESSAGE && lastTurn->events[i].text[0] != '\0') {
            n++;
        }
    }
    messages = (*env)->NewObjectArray(env, (jsize) n, stringClass, NULL);
    n = 0;
    for (i = 0; i < count; i++) {
        const BrogueBridgeEvent *e = &lastTurn->events[i];
        if (e->type == BROGUE_EVENT_MESSAGE && e->text[0] != '\0') {
            char text[BROGUE_BRIDGE_MESSAGE_LENGTH];
            memcpy(text, e->text, sizeof(text));
            text[sizeof(text) - 1] = '\0';
            (*env)->SetObjectArrayElement(env, messages, (jsize) n++, (*env)->NewStringUTF(env, text));
        }
    }
    return messages;
}

/* A question Brogue asked during the last action (the bridge answers no for now), or null. */
JNIEXPORT jstring JNICALL Java_doomdelver_brogue_BrogueNative_turnPrompt(JNIEnv *env, jclass cls) {
    char text[BROGUE_BRIDGE_MESSAGE_LENGTH];
    (void) cls;
    if (!lastTurnValid || lastTurn->prompt[0] == '\0') {
        return NULL;
    }
    memcpy(text, lastTurn->prompt, sizeof(text));
    text[sizeof(text) - 1] = '\0';
    return (*env)->NewStringUTF(env, text);
}

JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_refresh(JNIEnv *env, jclass cls) {
    BrogueBridgeResult result;
    (void) env; (void) cls;
    if (snapshot == NULL) {
        snapshot = (BrogueBridgeState *) malloc(sizeof(BrogueBridgeState));
        if (snapshot == NULL) {
            return (jint) BROGUE_BRIDGE_INVALID_STATE;
        }
    }
    result = brogue_bridge_get_state(snapshot);
    snapshotValid = result == BROGUE_BRIDGE_OK;
    return (jint) result;
}

JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_copyHeader(JNIEnv *env, jclass cls, jintArray out) {
    jint header[HEADER_SIZE];
    (void) cls;
    if (!snapshotValid) {
        return (jint) BROGUE_BRIDGE_INVALID_STATE;
    }
    if (out == NULL || (*env)->GetArrayLength(env, out) < HEADER_SIZE) {
        return RESULT_BAD_ARGUMENT;
    }
    header[0] = snapshot->width;
    header[1] = snapshot->height;
    header[2] = snapshot->depth;
    header[3] = snapshot->player.x;
    header[4] = snapshot->player.y;
    header[5] = snapshot->upStairsX;
    header[6] = snapshot->upStairsY;
    header[7] = snapshot->downStairsX;
    header[8] = snapshot->downStairsY;
    header[9] = snapshot->player.hp;
    header[10] = snapshot->player.maxHp;
    header[11] = (jint) snapshot->turn;
    (*env)->SetIntArrayRegion(env, out, 0, HEADER_SIZE, header);
    return (jint) BROGUE_BRIDGE_OK;
}

static jint cellBits(const BrogueBridgeCellState *c) {
    jint bits = 0;
    if (c->isSolid) bits |= CELL_SOLID;
    if (c->isWalkable) bits |= CELL_WALKABLE;
    if (c->blocksVision) bits |= CELL_BLOCKS_VISION;
    if (c->isDoor) bits |= CELL_DOOR;
    if (c->isSecret) bits |= CELL_SECRET;
    if (c->isLiquid) bits |= CELL_LIQUID;
    if (c->isDeepWater) bits |= CELL_DEEP_WATER;
    if (c->isMud) bits |= CELL_MUD;
    if (c->isLava) bits |= CELL_LAVA;
    if (c->isFire) bits |= CELL_FIRE;
    if (c->isGas) bits |= CELL_GAS;
    if (c->isChasm) bits |= CELL_CHASM;
    if (c->isBridge) bits |= CELL_BRIDGE;
    if (c->isStairsUp) bits |= CELL_STAIRS_UP;
    if (c->isStairsDown) bits |= CELL_STAIRS_DOWN;
    if (c->discovered) bits |= CELL_DISCOVERED;
    if (c->currentlyVisible) bits |= CELL_VISIBLE;
    if (c->magicMapped) bits |= CELL_MAGIC_MAPPED;
    return bits;
}

/*
 * Fills out[(y * width + x) * CELL_STRIDE + k] with, for k:
 *   0-3 tile type id per layer (dungeon, liquid, gas, surface)
 *   4   semantic bits (CELL_*)
 *   5   Brogue terrain flags, low 32 bits (T_*)
 *   6   foreground colour 0xRRGGBB
 *   7   machine number | terrain feature << 8
 *   8   gas volume (0 = no gas)
 *   9   gas colour 0xRRGGBB as the player sees it
 */
JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_copyCells(JNIEnv *env, jclass cls, jintArray out) {
    jint *buffer;
    jsize needed;
    uint32_t i;
    (void) cls;
    if (!snapshotValid) {
        return (jint) BROGUE_BRIDGE_INVALID_STATE;
    }
    if (snapshot->width <= 0 || snapshot->height <= 0) {
        return (jint) BROGUE_BRIDGE_INVALID_STATE;
    }
    needed = (jsize) snapshot->width * snapshot->height * CELL_STRIDE;
    if (out == NULL || (*env)->GetArrayLength(env, out) < needed) {
        return RESULT_BAD_ARGUMENT;
    }
    buffer = (jint *) calloc((size_t) needed, sizeof(jint));
    if (buffer == NULL) {
        return (jint) BROGUE_BRIDGE_INVALID_STATE;
    }
    for (i = 0; i < snapshot->cellCount && i < BROGUE_BRIDGE_MAX_CELLS; i++) {
        const BrogueBridgeCellState *c = &snapshot->cells[i];
        jint *o;
        if (c->x < 0 || c->y < 0 || c->x >= snapshot->width || c->y >= snapshot->height) {
            continue;
        }
        o = buffer + ((size_t) c->y * snapshot->width + c->x) * CELL_STRIDE;
        o[0] = c->layers[0];
        o[1] = c->layers[1];
        o[2] = c->layers[2];
        o[3] = c->layers[3];
        o[4] = cellBits(c);
        o[5] = (jint) (uint32_t) c->terrainFlags;
        o[6] = (c->foregroundRed << 16) | (c->foregroundGreen << 8) | c->foregroundBlue;
        o[7] = c->machineNumber | ((jint) c->terrainFeature << 8);
        o[8] = c->volume;
        o[9] = (c->appearance.gasRed << 16) | (c->appearance.gasGreen << 8) | c->appearance.gasBlue;
    }
    (*env)->SetIntArrayRegion(env, out, 0, needed, buffer);
    free(buffer);
    return (jint) BROGUE_BRIDGE_OK;
}

/*
 * Creatures of the last refresh, CREATURE_STRIDE longs each: id, kind, presentation kind
 * (what the player perceives, e.g. while hallucinating), x, y, hp, max hp, visibility
 * (0 hidden, 1 sensed, 2 direct), ally, large, alive, status flags. Returns the count, or <0.
 */
JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_copyCreatures(JNIEnv *env, jclass cls, jlongArray out) {
    uint32_t i, count;
    jlong row[CREATURE_STRIDE];
    (void) cls;
    if (!snapshotValid) {
        return RESULT_BAD_ARGUMENT;
    }
    count = snapshot->creatureCount < BROGUE_BRIDGE_MAX_CREATURES ? snapshot->creatureCount : BROGUE_BRIDGE_MAX_CREATURES;
    if (out == NULL || (*env)->GetArrayLength(env, out) < (jsize) (count * CREATURE_STRIDE)) {
        return RESULT_BAD_ARGUMENT;
    }
    for (i = 0; i < count; i++) {
        const BrogueBridgeCreatureState *c = &snapshot->creatures[i];
        row[0] = (jlong) c->id;
        row[1] = c->kind;
        row[2] = c->presentationKind;
        row[3] = c->x;
        row[4] = c->y;
        row[5] = c->hp;
        row[6] = c->maxHp;
        row[7] = (jlong) c->visibility;
        row[8] = c->isAlly;
        row[9] = c->isLarge;
        row[10] = c->alive;
        row[11] = (jlong) c->statusFlags;
        (*env)->SetLongArrayRegion(env, out, (jsize) (i * CREATURE_STRIDE), CREATURE_STRIDE, row);
    }
    return (jint) count;
}

/*
 * Items of the last refresh, ITEM_STRIDE longs each: id, category (Brogue's bit), kind, x, y,
 * quantity, carried, visible, potion colour (1-based, 0 none), kind known, equipped,
 * inventory letter, valid actions (BrogueBridgeItemActionFlags), equipment slot.
 * Returns the count, or <0.
 */
JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_copyItems(JNIEnv *env, jclass cls, jlongArray out) {
    uint32_t i, count;
    jlong row[ITEM_STRIDE];
    (void) cls;
    if (!snapshotValid) {
        return RESULT_BAD_ARGUMENT;
    }
    count = snapshot->itemCount < BROGUE_BRIDGE_MAX_ITEMS ? snapshot->itemCount : BROGUE_BRIDGE_MAX_ITEMS;
    if (out == NULL || (*env)->GetArrayLength(env, out) < (jsize) (count * ITEM_STRIDE)) {
        return RESULT_BAD_ARGUMENT;
    }
    for (i = 0; i < count; i++) {
        const BrogueBridgeItemState *it = &snapshot->items[i];
        row[0] = (jlong) it->id;
        row[1] = it->category;
        row[2] = it->kind;
        row[3] = it->x;
        row[4] = it->y;
        row[5] = it->quantity;
        row[6] = it->carried;
        row[7] = it->visible;
        row[8] = it->potionColor;
        row[9] = it->kindKnown;
        row[10] = it->equipped;
        row[11] = it->inventoryLetter;
        row[12] = (jlong) it->actionFlags;
        row[13] = it->equipmentSlot;
        (*env)->SetLongArrayRegion(env, out, (jsize) (i * ITEM_STRIDE), ITEM_STRIDE, row);
    }
    return (jint) count;
}

/* Brogue's own (knowledge-safe) name for the item at this index of the last refresh, or null. */
JNIEXPORT jstring JNICALL Java_doomdelver_brogue_BrogueNative_itemName(JNIEnv *env, jclass cls, jint index) {
    char text[BROGUE_BRIDGE_ITEM_NAME_LENGTH];
    (void) cls;
    if (!snapshotValid || index < 0 || (uint32_t) index >= snapshot->itemCount || index >= (jint) BROGUE_BRIDGE_MAX_ITEMS) {
        return NULL;
    }
    memcpy(text, snapshot->items[index].displayName, sizeof(text));
    text[sizeof(text) - 1] = '\0';
    return (*env)->NewStringUTF(env, text);
}

/* Brogue's description of the item at this index of the last refresh, or null. */
JNIEXPORT jstring JNICALL Java_doomdelver_brogue_BrogueNative_itemDetail(JNIEnv *env, jclass cls, jint index) {
    char text[BROGUE_BRIDGE_ITEM_DETAIL_LENGTH];
    (void) cls;
    if (!snapshotValid || index < 0 || (uint32_t) index >= snapshot->itemCount || index >= (jint) BROGUE_BRIDGE_MAX_ITEMS) {
        return NULL;
    }
    memcpy(text, snapshot->items[index].detailText, sizeof(text));
    text[sizeof(text) - 1] = '\0';
    return (*env)->NewStringUTF(env, text);
}

/*
 * An item command (BrogueBridgeCommandType: equip 1, unequip 2, throw 3, drop 4, apply 5,
 * staff 6, wand 7) on a carried item, with a target cell for throws and zaps. Like
 * performAction, its outcome becomes the last turn, and it may pause on a question.
 */
JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_performCommand(JNIEnv *env, jclass cls, jint type,
                                                                          jlong itemId, jint targetX, jint targetY,
                                                                          jint confirmed) {
    BrogueBridgeResult result;
    BrogueBridgeCommand command;
    (void) env; (void) cls;
    if (type <= BROGUE_COMMAND_ACTION || type >= BROGUE_COMMAND_COUNT || confirmed < 0 || confirmed > 255) {
        return RESULT_BAD_ARGUMENT;
    }
    if (lastTurn == NULL) {
        lastTurn = (BrogueBridgeTurnResult *) malloc(sizeof(BrogueBridgeTurnResult));
        if (lastTurn == NULL) {
            return (jint) BROGUE_BRIDGE_INVALID_STATE;
        }
    }
    memset(lastTurn, 0, sizeof(*lastTurn));
    memset(&command, 0, sizeof(command));
    command.apiVersion = BROGUE_BRIDGE_API_VERSION;
    command.type = (BrogueBridgeCommandType) type;
    command.itemId = (uint64_t) itemId;
    command.targetX = targetX;
    command.targetY = targetY;
    command.confirmed = (uint8_t) confirmed;
    snapshotValid = 0;
    result = brogue_bridge_perform_command(&command, lastTurn);
    lastTurnValid = 1;
    return (jint) result;
}

/*
 * The items offered by the item-choice question Brogue is paused on (e.g. which item to
 * identify). Returns the count (0 if none), or <0; out[count] holds 1 if cancelling is allowed.
 */
JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_pendingChoices(JNIEnv *env, jclass cls, jlongArray out) {
    BrogueBridgeInteraction pending;
    uint32_t i, count;
    (void) cls;
    memset(&pending, 0, sizeof(pending));
    if (brogue_bridge_get_interaction(&pending) != BROGUE_BRIDGE_OK || pending.kind != BROGUE_INTERACTION_ITEM_CHOICE) {
        return 0;
    }
    count = pending.choiceCount < BROGUE_BRIDGE_MAX_ITEM_CHOICES ? pending.choiceCount : BROGUE_BRIDGE_MAX_ITEM_CHOICES;
    if (out == NULL || (*env)->GetArrayLength(env, out) < (jsize) (count + 1)) {
        return RESULT_BAD_ARGUMENT;
    }
    for (i = 0; i < count; i++) {
        jlong id = (jlong) pending.choiceItemIds[i];
        (*env)->SetLongArrayRegion(env, out, (jsize) i, 1, &id);
    }
    {
        jlong cancel = pending.cancelAllowed ? 1 : 0;
        (*env)->SetLongArrayRegion(env, out, (jsize) count, 1, &cancel);
    }
    return (jint) count;
}

/* Answers an item-choice question with one of its offered items and finishes the command. */
JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_respondItem(JNIEnv *env, jclass cls, jlong itemId) {
    BrogueBridgeInteraction pending;
    BrogueBridgeInteractionResponse response;
    BrogueBridgeResult result;
    (void) env; (void) cls;
    memset(&pending, 0, sizeof(pending));
    result = brogue_bridge_get_interaction(&pending);
    if (result != BROGUE_BRIDGE_OK) {
        return (jint) result;
    }
    if (pending.kind != BROGUE_INTERACTION_ITEM_CHOICE) {
        return (jint) BROGUE_BRIDGE_INVALID_STATE;
    }
    if (lastTurn == NULL) {
        lastTurn = (BrogueBridgeTurnResult *) malloc(sizeof(BrogueBridgeTurnResult));
        if (lastTurn == NULL) {
            return (jint) BROGUE_BRIDGE_INVALID_STATE;
        }
    }
    memset(&response, 0, sizeof(response));
    response.apiVersion = BROGUE_BRIDGE_API_VERSION;
    response.token = pending.token;
    response.expectedRevision = pending.revision;
    response.answer = BROGUE_ANSWER_ITEM;
    response.itemId = (uint64_t) itemId;
    memset(lastTurn, 0, sizeof(*lastTurn));
    snapshotValid = 0;
    result = brogue_bridge_respond(&response, lastTurn);
    lastTurnValid = 1;
    return (jint) result;
}

/* Brogue's name for a monster kind ("rat", "goblin conjurer"…), or null. */
JNIEXPORT jstring JNICALL Java_doomdelver_brogue_BrogueNative_monsterName(JNIEnv *env, jclass cls, jint kind) {
    uint32_t i;
    (void) cls;
    if (catalog == NULL) {
        catalog = (BrogueBridgeMonsterCatalog *) malloc(sizeof(BrogueBridgeMonsterCatalog));
        if (catalog == NULL) {
            return NULL;
        }
        memset(catalog, 0, sizeof(*catalog));
        if (brogue_bridge_get_monster_catalog(catalog) != BROGUE_BRIDGE_OK) {
            free(catalog);
            catalog = NULL;
            return NULL;
        }
    }
    for (i = 0; i < catalog->count && i < BROGUE_BRIDGE_MAX_MONSTER_KINDS; i++) {
        if (catalog->kinds[i].kind == kind) {
            char text[BROGUE_BRIDGE_MONSTER_NAME_LENGTH];
            memcpy(text, catalog->kinds[i].name, sizeof(text));
            text[sizeof(text) - 1] = '\0';
            return (*env)->NewStringUTF(env, text);
        }
    }
    return NULL;
}

/*
 * Events of the last action, EVENT_STRIDE longs each: type, entity id, source entity id,
 * target entity id, amount, flags, x, y, to x, to y, from x, from y, item id, item category,
 * item kind, and five fields whose meaning depends on the type (BROGUE_EVENT_BOLT: corners,
 * back colour, fore colour, bolt flags, magnitude). Returns the count, or <0.
 */
JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_copyTurnEvents(JNIEnv *env, jclass cls, jlongArray out) {
    uint32_t i, count;
    jlong row[EVENT_STRIDE];
    (void) cls;
    if (!lastTurnValid) {
        return 0;
    }
    count = lastTurn->eventCount < BROGUE_BRIDGE_MAX_EVENTS ? lastTurn->eventCount : BROGUE_BRIDGE_MAX_EVENTS;
    if (out == NULL || (*env)->GetArrayLength(env, out) < (jsize) (count * EVENT_STRIDE)) {
        return RESULT_BAD_ARGUMENT;
    }
    for (i = 0; i < count; i++) {
        const BrogueBridgeEvent *e = &lastTurn->events[i];
        row[0] = (jlong) e->type;
        row[1] = (jlong) e->entityId;
        row[2] = (jlong) e->sourceEntityId;
        row[3] = (jlong) e->targetEntityId;
        row[4] = e->amount;
        row[5] = (jlong) e->eventFlags;
        row[6] = e->x;
        row[7] = e->y;
        row[8] = e->toX;
        row[9] = e->toY;
        row[10] = e->fromX;
        row[11] = e->fromY;
        row[12] = (jlong) e->itemId;
        row[13] = e->itemCategory;
        row[14] = e->itemKind;
        row[15] = (jlong) e->beforeCellFlags;
        row[16] = (jlong) e->afterCellFlags;
        row[17] = (jlong) e->beforeTerrainFlags;
        row[18] = (jlong) e->afterTerrainFlags;
        row[19] = e->beforeDungeon;
        (*env)->SetLongArrayRegion(env, out, (jsize) (i * EVENT_STRIDE), EVENT_STRIDE, row);
    }
    return (jint) count;
}

/* The text of event {@code index} of the last action (a bolt's name, a message), or null. */
JNIEXPORT jstring JNICALL Java_doomdelver_brogue_BrogueNative_turnEventText(JNIEnv *env, jclass cls, jint index) {
    char text[BROGUE_BRIDGE_MESSAGE_LENGTH];
    uint32_t count;
    (void) cls;
    if (!lastTurnValid) {
        return NULL;
    }
    count = lastTurn->eventCount < BROGUE_BRIDGE_MAX_EVENTS ? lastTurn->eventCount : BROGUE_BRIDGE_MAX_EVENTS;
    if (index < 0 || (uint32_t) index >= count || lastTurn->events[index].text[0] == '\0') {
        return NULL;
    }
    memcpy(text, lastTurn->events[index].text, sizeof(text));
    text[sizeof(text) - 1] = '\0';
    return (*env)->NewStringUTF(env, text);
}

JNIEXPORT jstring JNICALL Java_doomdelver_brogue_BrogueNative_tileTypeName(JNIEnv *env, jclass cls, jint id) {
    (void) cls;
    if (id < 0 || id >= NUMBER_TILETYPES || brogueTileTypeNames[id] == NULL) {
        return NULL;
    }
    return (*env)->NewStringUTF(env, brogueTileTypeNames[id]);
}

JNIEXPORT jstring JNICALL Java_doomdelver_brogue_BrogueNative_describeState(JNIEnv *env, jclass cls) {
    char text[640];
    jint result = Java_doomdelver_brogue_BrogueNative_refresh(env, cls);
    if (result != BROGUE_BRIDGE_OK) {
        snprintf(text, sizeof(text), "get_state failed: %s", brogue_bridge_result_name((BrogueBridgeResult) result));
        return (*env)->NewStringUTF(env, text);
    }
    snprintf(text, sizeof(text),
             "seed %llu, depth %d, turn %llu, map %dx%d (%u cells), player at (%d,%d) HP %d/%d, "
             "%u creatures, %u items, stairs up (%d,%d) down (%d,%d), last message: \"%s\"",
             (unsigned long long) snapshot->gameSeed, snapshot->depth, (unsigned long long) snapshot->turn,
             snapshot->width, snapshot->height, snapshot->cellCount,
             snapshot->player.x, snapshot->player.y, snapshot->player.hp, snapshot->player.maxHp,
             snapshot->creatureCount, snapshot->itemCount,
             snapshot->upStairsX, snapshot->upStairsY, snapshot->downStairsX, snapshot->downStairsY,
             snapshot->messageCount > 0 ? snapshot->messages[snapshot->messageCount - 1] : "");
    return (*env)->NewStringUTF(env, text);
}

JNIEXPORT jstring JNICALL Java_doomdelver_brogue_BrogueNative_resultName(JNIEnv *env, jclass cls, jint result) {
    (void) cls;
    if (result == RESULT_BAD_ARGUMENT) {
        return (*env)->NewStringUTF(env, "BAD_ARGUMENT");
    }
    return (*env)->NewStringUTF(env, brogue_bridge_result_name((BrogueBridgeResult) result));
}

/*
 * Brogue's light on every cell (red, green, blue per cell, row by row; 100 = fully lit), from
 * brogue_bridge_copy_light. Returns the number of cells, or a negative result.
 */
JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_copyLight(JNIEnv *env, jclass cls, jshortArray out) {
    static int16_t light[BROGUE_BRIDGE_MAX_CELLS * 3];
    int32_t count;
    (void) cls;
    if (out == NULL) {
        return RESULT_BAD_ARGUMENT;
    }
    count = brogue_bridge_copy_light(light, (uint32_t) (sizeof(light) / sizeof(light[0])));
    if (count < 0) {
        return (jint) BROGUE_BRIDGE_INVALID_STATE;
    }
    if ((*env)->GetArrayLength(env, out) < count * 3) {
        return RESULT_BAD_ARGUMENT;
    }
    (*env)->SetShortArrayRegion(env, out, 0, count * 3, (const jshort *) light);
    return (jint) count;
}

/* A Java string from bridge text (ASCII; anything else becomes '?', as NewStringUTF wants modified UTF-8). */
static jstring asciiString(JNIEnv *env, const char *text, size_t capacity) {
    char copy[BROGUE_BRIDGE_LOOK_DETAIL_LENGTH];
    size_t i;
    if (capacity > sizeof(copy)) {
        capacity = sizeof(copy);
    }
    for (i = 0; i + 1 < capacity && text[i] != '\0'; i++) {
        copy[i] = (text[i] & 0x80) ? '?' : text[i];
    }
    copy[i] = '\0';
    return (*env)->NewStringUTF(env, copy);
}

/*
 * Brogue's sidebar rows for the player (id 1) or a creature the player can see, one string per
 * row: "kind<TAB>red<TAB>green<TAB>blue<TAB>amount<TAB>maximum<TAB>text". Null if not shown.
 */
JNIEXPORT jobjectArray JNICALL Java_doomdelver_brogue_BrogueNative_sidebar(JNIEnv *env, jclass cls, jlong entityId) {
    static BrogueBridgeSidebarRow rows[BROGUE_BRIDGE_MAX_SIDEBAR_ROWS];
    jobjectArray out;
    int32_t count, i;
    (void) cls;
    count = brogue_bridge_sidebar((uint64_t) entityId, rows, BROGUE_BRIDGE_MAX_SIDEBAR_ROWS);
    if (count < 0) {
        return NULL;
    }
    out = (*env)->NewObjectArray(env, (jsize) count, (*env)->FindClass(env, "java/lang/String"), NULL);
    for (i = 0; i < count; i++) {
        char line[BROGUE_BRIDGE_SIDEBAR_TEXT_LENGTH + 96];
        char text[BROGUE_BRIDGE_SIDEBAR_TEXT_LENGTH];
        memcpy(text, rows[i].text, sizeof(text));
        text[sizeof(text) - 1] = '\0';
        snprintf(line, sizeof(line), "%u\t%u\t%u\t%u\t%ld\t%ld\t%s", rows[i].kind, rows[i].red, rows[i].green,
                 rows[i].blue, (long) rows[i].amount, (long) rows[i].maximum, text);
        (*env)->SetObjectArrayElement(env, out, i, asciiString(env, line, sizeof(line)));
    }
    return out;
}

/*
 * Brogue's look at a cell (what hovering the mouse over it shows in Brogue): {kind, title,
 * summary, detail}, kind being BrogueBridgeLookKind as a number. Summary is Brogue's one-line
 * description ("you see a jackal."); detail is the full text for a creature or item. Null on error.
 */
JNIEXPORT jobjectArray JNICALL Java_doomdelver_brogue_BrogueNative_inspectCell(JNIEnv *env, jclass cls, jint x, jint y) {
    static BrogueBridgeLookResult look;
    jobjectArray out;
    char kind[16];
    (void) cls;
    if (brogue_bridge_inspect_cell(x, y, &look) != BROGUE_BRIDGE_OK) {
        return NULL;
    }
    out = (*env)->NewObjectArray(env, 4, (*env)->FindClass(env, "java/lang/String"), NULL);
    snprintf(kind, sizeof(kind), "%d", (int) look.kind);
    (*env)->SetObjectArrayElement(env, out, 0, (*env)->NewStringUTF(env, kind));
    (*env)->SetObjectArrayElement(env, out, 1, asciiString(env, look.title, sizeof(look.title)));
    (*env)->SetObjectArrayElement(env, out, 2, asciiString(env, look.summary, sizeof(look.summary)));
    (*env)->SetObjectArrayElement(env, out, 3, asciiString(env, look.detail, sizeof(look.detail)));
    return out;
}

/* --- Save and load: Brogue's own .broguesave format, through brogue_bridge_persistence --- */

/* The last persistence answer, and the request (its 4 KB path is kept off the stack). */
static BrogueBridgePersistenceState persistState;
static BrogueBridgePersistenceRequest persistRequest;

/*
 * One persistence operation (BrogueBridgePersistenceOperation). Every operation but PROBE and
 * STATUS must name the bridge's current session and revision, so STATUS is asked first.
 * path is UTF-8 (may be null); consume says whether LOAD_FINISH deletes the save it loaded.
 * Returns the bridge result; persistInfo() and persistError() describe the answer.
 */
JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_persist(JNIEnv *env, jclass cls, jint op, jstring path, jboolean consume) {
    BrogueBridgeResult result;
    (void) cls;
    memset(&persistRequest, 0, sizeof(persistRequest));
    persistRequest.apiVersion = BROGUE_BRIDGE_API_VERSION;
    persistRequest.operation = BROGUE_PERSIST_STATUS;
    result = brogue_bridge_persistence(&persistRequest, &persistState);
    if (op == BROGUE_PERSIST_STATUS) {
        return (jint) result;
    }
    persistRequest.operation = (BrogueBridgePersistenceOperation) op;
    persistRequest.expectedRevision = persistState.revision;
    persistRequest.expectedSession = persistState.session;
    persistRequest.consumeSource = consume ? 1 : 0;
    if (path != NULL) {
        const char *utf = (*env)->GetStringUTFChars(env, path, NULL);
        size_t length;
        if (utf == NULL) {
            return RESULT_BAD_ARGUMENT;
        }
        length = strlen(utf);
        if (length >= sizeof(persistRequest.path)) {
            (*env)->ReleaseStringUTFChars(env, path, utf);
            return RESULT_BAD_ARGUMENT;
        }
        memcpy(persistRequest.path, utf, length + 1);
        (*env)->ReleaseStringUTFChars(env, path, utf);
    }
    snapshotValid = 0;
    lastTurnValid = 0;
    return (jint) brogue_bridge_persistence(&persistRequest, &persistState);
}

/* The last persistence answer: phase, session, revision, game seed, completed turns, total turns, mode, error code. */
JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_persistInfo(JNIEnv *env, jclass cls, jlongArray out) {
    jlong values[8];
    (void) cls;
    if (out == NULL || (*env)->GetArrayLength(env, out) < 8) {
        return RESULT_BAD_ARGUMENT;
    }
    values[0] = (jlong) persistState.phase;
    values[1] = (jlong) persistState.session;
    values[2] = (jlong) persistState.revision;
    values[3] = (jlong) persistState.gameSeed;
    values[4] = (jlong) persistState.completedTurns;
    values[5] = (jlong) persistState.totalTurns;
    values[6] = (jlong) persistState.mode;
    values[7] = (jlong) persistState.errorCode;
    (*env)->SetLongArrayRegion(env, out, 0, 8, values);
    return (jint) BROGUE_BRIDGE_OK;
}

/* The last persistence answer's error text ("" when it succeeded). */
JNIEXPORT jstring JNICALL Java_doomdelver_brogue_BrogueNative_persistError(JNIEnv *env, jclass cls) {
    char text[sizeof(persistState.error)];
    (void) cls;
    memcpy(text, persistState.error, sizeof(text));
    text[sizeof(text) - 1] = '\0';
    return (*env)->NewStringUTF(env, text);
}

/*
 * How the game stands at the last refresh: outcome (BrogueBridgeGameOutcome), score, depth,
 * deepest depth, turn, game ended, player alive, state hash.
 */
JNIEXPORT jint JNICALL Java_doomdelver_brogue_BrogueNative_gameResult(JNIEnv *env, jclass cls, jlongArray out) {
    jlong values[8];
    (void) cls;
    if (!snapshotValid) {
        return (jint) BROGUE_BRIDGE_INVALID_STATE;
    }
    if (out == NULL || (*env)->GetArrayLength(env, out) < 8) {
        return RESULT_BAD_ARGUMENT;
    }
    values[0] = (jlong) snapshot->gameResult.outcome;
    values[1] = (jlong) snapshot->gameResult.score;
    values[2] = (jlong) snapshot->gameResult.depth;
    values[3] = (jlong) snapshot->gameResult.deepestDepth;
    values[4] = (jlong) snapshot->gameResult.turn;
    values[5] = (jlong) snapshot->player.gameHasEnded;
    values[6] = (jlong) snapshot->player.alive;
    values[7] = (jlong) snapshot->stateHash;
    (*env)->SetLongArrayRegion(env, out, 0, 8, values);
    return (jint) BROGUE_BRIDGE_OK;
}

/* Brogue's words for how the game ended: 0 = cause ("Killed by a jackal on depth 3"), 1 = summary. */
JNIEXPORT jstring JNICALL Java_doomdelver_brogue_BrogueNative_gameResultText(JNIEnv *env, jclass cls, jint which) {
    char text[BROGUE_BRIDGE_GAME_OVER_SUMMARY_LENGTH];
    const char *source;
    size_t size;
    (void) cls;
    if (!snapshotValid || (which != 0 && which != 1)) {
        return NULL;
    }
    source = which == 0 ? snapshot->gameResult.cause : snapshot->gameResult.summary;
    size = which == 0 ? sizeof(snapshot->gameResult.cause) : sizeof(snapshot->gameResult.summary);
    memcpy(text, source, size);
    text[size - 1] = '\0';
    return (*env)->NewStringUTF(env, text);
}

JNIEXPORT void JNICALL Java_doomdelver_brogue_BrogueNative_shutdown(JNIEnv *env, jclass cls) {
    (void) env; (void) cls;
    snapshotValid = 0;
    lastTurnValid = 0;
    brogue_bridge_shutdown();
}
