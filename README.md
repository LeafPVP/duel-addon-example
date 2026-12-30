# duel 미니게임 애드온 예제

duel에 미니게임을 추가하는 애드온을 만드는 방법을 예제와 함께 설명합니다. Paper 플러그인을 만들어 본 적이 있다고 가정합니다.

`src/`에는 이 문서에서 설명하는 예제 미니게임 "마지막 생존"이 들어 있습니다. 더 큰 예제가 필요하면 실제로 쓰이는 [스모 애드온](https://github.com/LeafPVP/sumo)을, 메서드별 자세한 규칙은 [Javadoc](https://repo.pvp.expert/javadoc/snapshots/dev/giqnt/leafpvp/leafpvp-duel-api/2.3.0-SNAPSHOT)을 봅니다.

1. [전체 구조](#전체-구조)
2. [프로젝트 만들기](#프로젝트-만들기)
3. [예제 살펴보기](#예제-살펴보기)
4. [한 판의 흐름](#한-판의-흐름)
5. [duel이 하는 일, 애드온이 하는 일](#duel이-하는-일-애드온이-하는-일)
6. [인원과 팀 규칙](#인원과-팀-규칙)
7. [기능 추가하기](#기능-추가하기)
8. [서버에 올리기](#서버에-올리기)
9. [자주 하는 실수](#자주-하는-실수)
10. [스모 코드 보는 순서](#스모-코드-보는-순서)

## 전체 구조

서버는 두 종류이고, **같은 애드온 jar를 양쪽에 모두 넣습니다.**

| 서버 | 하는 일 | 애드온에서 쓰이는 것 |
| --- | --- | --- |
| 로비 | 큐, 듀얼 신청, 파티 대결, 설정 화면 | 이름, 아이콘, 인원 규칙, 설정 항목 |
| 게임 서버 | 실제 경기 | 월드 생성, 경기 진행, 이벤트 처리 |

애드온을 이루는 타입은 네 가지입니다.

| 타입 | 역할 | 만들어지는 시점 |
| --- | --- | --- |
| `Addon` | jar의 진입점. 미니게임 목록을 돌려주고 리스너와 명령어를 등록합니다. | 서버마다 하나 |
| `Minigame` | 게임의 선언(이름, 규칙, 설정)과 경기 생성 | 서버마다 하나 |
| `MinigameMatch` | 한 판의 진행 | **판마다 새로** |
| `MinigameContext` | 그 판의 월드, 팀, 설정, 종료 등 duel이 주는 도구 | 판마다 새로 |

게임 서버 하나에서 여러 경기가 동시에 진행됩니다. 경기별 상태는 `Minigame`이 아니라 `MinigameMatch`에 둡니다.

## 프로젝트 만들기

Java 25가 필요합니다. duel API는 공개 Maven 저장소에 있어 로그인 없이 받을 수 있습니다. 전체 설정은 [`build.gradle.kts`](build.gradle.kts)에 있고, 필요한 것은 저장소와 의존성 두 개씩입니다.

```kotlin
repositories {
    maven("https://repo.pvp.expert/snapshots")
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.3.build.+")
    compileOnly("dev.giqnt.leafpvp:leafpvp-duel-api:2.3.0-SNAPSHOT")
}
```

애드온 정보는 [`src/main/resources/addon.yml`](src/main/resources/addon.yml)에 적습니다. `main`은 진입점 클래스의 전체 이름입니다.

```yaml
id: last-standing
name: Last Standing
version: 1.0.0
main: com.example.laststanding.LastStandingAddon
api-version: "2.3"
```

- 애드온과 미니게임의 `id`는 소문자, 숫자, `-`, `_`만 쓸 수 있습니다. **미니게임 `id()`는 공개한 뒤에 바꾸면 안 되므로** 처음에 잘 정합니다. 서버에 이미 있는 다른 미니게임이나 킷 모드의 id와 겹치면 애드온을 불러오지 않습니다.
- `api-version`은 **따옴표로 감쌉니다.** major가 서버와 다르거나 minor가 서버보다 높으면 애드온을 불러오지 않습니다.
- `plugin.yml`은 필요 없습니다. 애드온은 Paper 플러그인이 아닙니다.
- Paper와 duel API에 없는 라이브러리는 애드온 jar에 넣어야 합니다.

이 예제는 `./gradlew build`로 빌드하고, 결과물은 `build/libs/last-standing.jar`입니다.

## 예제 살펴보기

마지막까지 살아남은 팀이 이기는 게임입니다. 파일 세 개로 큐, 듀얼 신청, 파티 대결, 선승제까지 지원합니다.

### 1. 진입점: [`LastStandingAddon`](src/main/java/com/example/laststanding/LastStandingAddon.java)

```java
@Override
public List<Minigame> minigames() {
    return List.of(lastStanding);
}

@Override
public void enable(AddonContext context) {
    if (context.role() != AddonContext.ServerRole.GAME) return;
    context.plugin().getServer().getPluginManager().registerEvents(lastStanding, context.plugin());
}
```

`enable`은 로비와 게임 서버에서 모두 호출됩니다. 경기용 리스너는 게임 서버에서만 등록합니다.

### 2. 선언과 이벤트: [`LastStanding`](src/main/java/com/example/laststanding/LastStanding.java)

이름, 아이콘, 인원 규칙을 선언하고, `start`에서 판마다 새 `LastStandingMatch`를 만듭니다.

```java
@Override
public MinigameMatch start(MinigameContext context) {
    LastStandingMatch match = new LastStandingMatch(context);
    matches.put(context.world(), match);
    return match;
}

@EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
public void onWorldUnload(WorldUnloadEvent event) {
    matches.remove(event.getWorld());
}

@EventHandler(ignoreCancelled = true)
public void onDamage(EntityDamageEvent event) {
    if (!(event.getEntity() instanceof Player victim)) return;
    LastStandingMatch match = matches.get(victim.getWorld());
    if (match != null && !match.allowsDamage(victim, event.getDamageSource().getCausingEntity())) {
        event.setCancelled(true);
    }
}
```

Bukkit 이벤트는 서버의 모든 경기에서 들어옵니다. 그래서 월드를 키로 경기를 찾고, 없으면 무시합니다. 경기는 판이 끝날 때가 아니라 `WorldUnloadEvent`에서 지웁니다. 판이 끝나도 결과가 표시되는 몇 초 동안 플레이어가 그 월드에 남아 있기 때문입니다.

### 3. 한 판의 진행: [`LastStandingMatch`](src/main/java/com/example/laststanding/LastStandingMatch.java)

```java
@Override
public void onJoin(Player player) {
    reset(player);
    player.teleport(spawnOf(teamOf(player.getUniqueId())));
}

@Override
public void onReady(Set<UUID> present) {
    alive.addAll(present);
    context.startCountdown(this::begin);
}

@Override
public void onQuit(Player player) {
    eliminate(player);
}
```

사망과 퇴장은 모두 `eliminate`로 모이고, 남은 팀이 하나면 판을 끝냅니다.

```java
private void eliminate(Player player) {
    if (!alive.remove(player.getUniqueId())) return;
    context.world().sendMessage(Component.text(player.getName() + " 탈락!"));
    List<Integer> teams = alive.stream().map(this::teamOf).distinct().toList();
    if (teams.size() <= 1) {
        context.end(teams.isEmpty() ? null : teams.getFirst());
    }
}
```

예제는 카운트다운 중에 피해만 막고 이동은 막지 않습니다. 이동까지 막는 방법은 스모의 [`SumoMatch`](https://github.com/LeafPVP/sumo/blob/main/src/main/java/dev/giqnt/leafpvp/sumo/SumoMatch.java)에 있는 `onMove`를 참고합니다.

## 한 판의 흐름

모든 콜백은 게임 서버의 메인 스레드에서 호출됩니다.

```text
createWorld()   이 판의 월드를 만든다 (기본: 고른 맵 중 하나를 복사)
start()         MinigameMatch를 만들어 돌려준다. 아직 플레이어가 없다
onJoin()        참가자가 들어올 때마다. 초기화하고 시작 위치로 옮긴다
onReady()       입장이 끝났다. 여기서 판을 시작한다
  ...           이벤트와 스케줄러로 게임을 진행한다
context.end()   애드온이 승패를 정해 호출한다
onEnd()         판이 끝났다. 스케줄러 작업과 보스바를 정리한다
```

| 상황 | 동작 |
| --- | --- |
| 1판 입장 | 모두 접속하거나 30초가 지나면 `onReady`가 호출됩니다. 남은 팀이 둘보다 적으면 `onReady` 없이 경기가 취소되고 `onEnd`가 호출됩니다. |
| 퇴장 | `onJoin`을 받은 참가자가 나가면 `onQuit`이 호출됩니다. 입장을 기다리는 동안에도 호출될 수 있습니다. 그 플레이어는 이번 판에서 탈락입니다. |
| 늦은 접속, 재접속 | 이번 판은 관전하고 `onSpectatorJoin`이 호출됩니다. 다음 판에는 다시 참가합니다. |
| 관전자 | 관전 모드로 월드 스폰에 들어온 뒤 `onSpectatorJoin`이 호출됩니다. |
| 선승제의 다음 판 | 새 월드에서 `createWorld`부터 다시 시작합니다. `MinigameMatch`도 새로 만들어집니다. |

`context.end(team)`에는 `context.teams()`의 인덱스를 넘깁니다. `null`은 무승부입니다.

`context.end()`와 `context.startCountdown()`은 `onReady`부터 부를 수 있습니다. `start`나 `onJoin`에서 `startCountdown`을 부르면 아무 일도 일어나지 않고, 넘긴 작업도 실행되지 않습니다.

판에 없는 참가자도 `teams()`에는 그대로 남으므로 팀 인덱스는 경기 내내 바뀌지 않습니다. 실제로 이번 판을 뛰는 사람은 `onReady`의 `present`로 확인합니다.

## duel이 하는 일, 애드온이 하는 일

| duel이 합니다 | 애드온이 합니다 |
| --- | --- |
| 매칭, 서버 이동, 입장 대기 | `onJoin`에서 게임 모드, 인벤토리, 체력, 효과 초기화 |
| 월드 생성과 삭제 | 시작 위치로 텔레포트 |
| 3초 카운트다운(`startCountdown`). 모두 웅크리면 바로 끝납니다. | 카운트다운 중 이동과 피해 막기 |
| 승패 발표, 점수, 로비 이동 | 승패 판정과 `context.end()` 호출 |
| 이름표, 탭리스트, 기본 사이드바 | 같은 팀끼리의 피해 막기 |
| 관전자 입장 | 탈락자를 관전 모드로 바꾸기 |

duel은 미니게임의 피해, 블록 설치·파괴, 아이템 버리기, 배고픔을 **전혀 막지 않습니다.** 막아야 하는 것은 애드온이 직접 취소합니다.

반대로 **플레이어끼리 몸으로 밀리는 충돌은 항상 꺼져 있고** 애드온에서 켤 수 없습니다. 공격 넉백은 그대로 적용됩니다.

### 사망과 부활

예제처럼 `PlayerDeathEvent`를 취소하고 관전 모드로 바꾸는 방법이 가장 간단합니다. 실제로 죽게 둔다면 duel도 같은 이벤트를 처리한다는 점에 주의합니다.

- **사망 메시지**: duel이 `NORMAL` 우선순위에서 지웁니다. 쓰려면 `LOW`에서 읽어 직접 보냅니다.
- **부활 위치**: duel이 `NORMAL` 우선순위에서 메인 월드 스폰으로 정합니다. 바꾸려면 `PlayerRespawnEvent`를 `HIGH`에서 처리합니다.

## 인원과 팀 규칙

| 메서드 | 정하는 것 | 예 |
| --- | --- | --- |
| `teamRule()` | 팀을 어떻게 나누는지 | `TeamRule.fixed(2)`: 항상 2팀 |
| `queueRule()` | 큐에서 몇 명이 모이면 시작하는지 | `QueueRule.range(8, 16, 60)`: 8명부터 60초를 세고 16명이면 바로 시작 |
| `partyRule()` | 참가할 수 있는 전체 인원 | `PartyRule.of(PartyRule.min(2), PartyRule.multipleOf(2))`: 짝수 인원 |

자주 쓰는 조합입니다.

| 게임 | `teamRule()` | `queueRule()` | `partyRule()` 조건 |
| --- | --- | --- | --- |
| 1대1 | `TeamRule.fixed(2)` | `QueueRule.fixed(2)` | `min(2)`, `max(2)` |
| 8~16명 개인전 | `TeamRule.ffaOnly()` | `QueueRule.range(8, 16, 60)` | `min(8)`, `max(16)` |
| 2~8팀, 개인전도 가능 | `TeamRule.range(2, 8).withFfa()` | `QueueRule.fixed(4)` | `min(2)` |
| 큐 없이 파티 전용 | `TeamRule.fixed(2)` | `null` | `min(4)` |

- 팀은 최대 8개입니다. 개인전에서는 모두가 각자 한 팀입니다.
- 큐로 시작할 수 있는 모든 인원이 `partyRule()`을 만족하고 기본 팀 수를 채울 수 있어야 합니다. 아니면 애드온을 불러오지 않습니다.
- `/duel`은 항상 2명이라, 최소 인원이 3명 이상이면 듀얼 신청으로는 고를 수 없습니다.

## 기능 추가하기

선언하는 메서드(`options()`, `kitItems()`, `queueMenu()` 등)는 `enable`보다 먼저 한 번만 읽습니다. `enable`에서 만든 값을 돌려주면 반영되지 않습니다. `resourcePack()`만 예외입니다.

### 경기 설정

듀얼 신청과 파티 대결에서 고를 수 있는 항목입니다. 설정 화면은 duel이 그립니다.

```java
@Override
public List<MinigameOption> options() {
    return List.of(
            new MinigameOption.Numeric(
                    "lives", "목숨", Material.TOTEM_OF_UNDYING, List.of("탈락하기 전까지 죽을 수 있는 횟수"), 1, 10, 1, 3, false),
            new MinigameOption.Toggle("hide_health", "체력 숨기기", Material.BEETROOT, List.of(), false),
            new MinigameOption.Choice(
                    "weapon",
                    "무기",
                    Material.IRON_SWORD,
                    List.of(),
                    List.of(new MinigameOption.Value("sword", "검"), new MinigameOption.Value("axe", "도끼")),
                    "sword"),
            new MinigameOption.MultiChoice(
                    "items",
                    "나오는 아이템",
                    Material.CHEST,
                    List.of(),
                    List.of(
                            new MinigameOption.Value("pearl", "엔더 진주", Material.ENDER_PEARL),
                            new MinigameOption.Value("apple", "황금 사과", Material.GOLDEN_APPLE)),
                    Set.of("pearl", "apple")));
}
```

경기에서는 `settings()`로 읽습니다. 모든 키가 항상 채워져 있고, **큐로 시작한 경기는 언제나 기본값입니다.**

```java
JsonObject settings = context.settings();
int lives = settings.get("lives").getAsInt();
boolean hideHealth = settings.get("hide_health").getAsBoolean();
String weapon = settings.get("weapon").getAsString();
List<String> items = settings.getAsJsonArray("items").asList().stream()
        .map(JsonElement::getAsString)
        .toList();
```

항목이 많으면 `MinigameOption.Group`으로 묶습니다. 이 형식들로 표현할 수 없는 값은 `MinigameOption.Custom`으로 직접 화면을 엽니다.

### 기본템과 배치 저장

`kitItems()`를 선언하면 플레이어가 로비에서 기본템의 위치를 바꿔 저장할 수 있습니다. 미니게임은 로비 핫바의 키트 설정 메뉴에 나옵니다. 배열의 인덱스는 `PlayerInventory#getContents()`의 슬롯 번호입니다.

```java
@Override
public ItemStack[] kitItems() {
    return kit(16);
}

static ItemStack[] kit(int arrows) {
    ItemStack[] items = new ItemStack[41];
    items[0] = new ItemStack(Material.IRON_SWORD);
    items[1] = new ItemStack(Material.BOW);
    items[2] = new ItemStack(Material.ARROW, arrows);
    items[40] = new ItemStack(Material.SHIELD);
    return items;
}
```

경기에서는 `arrangeKit`으로 저장된 배치를 적용해 지급합니다. `MyMinigame`은 위 `kit` 메서드가 있는 클래스입니다. 배치는 비동기로 불러오므로, 그 사이 플레이어가 나가거나 탈락하지 않았는지 지급하기 전에 확인합니다.

```java
private void giveKit(Player player) {
    UUID uuid = player.getUniqueId();
    context.arrangeKit(uuid, MyMinigame.kit(16)).thenAccept(items -> {
        if (player.isOnline() && alive.contains(uuid)) {
            player.getInventory().setContents(items);
        }
    });
}
```

`giveKit`은 `onReady`에서 `alive`를 채운 뒤에 부릅니다. 예제라면 카운트다운이 끝난 `begin()`입니다. `onJoin`에서 부르면 첫 판에는 `alive`가 아직 비어 있어 아무것도 지급되지 않습니다.

저장된 배치는 슬롯 번호로 아이템을 찾습니다. 공개한 뒤에는 **아이템의 슬롯을 바꾸지 않습니다.**

### 맵마다 다른 값

좌표처럼 맵마다 다른 값은 맵 폴더에 파일로 둡니다. 로비와 게임 서버가 이 폴더를 공유합니다. `context.mapFolder()`로 경로를 얻고 **판마다 다시 읽습니다.** `map.json`과 `region/`은 duel이 쓰는 이름이라 피합니다.

스모의 [`ArenaSpec`](https://github.com/LeafPVP/sumo/blob/main/src/main/java/dev/giqnt/leafpvp/sumo/ArenaSpec.java)이 이 방식입니다. 경기장 중심, 시작 반지름, 탈락 높이를 `sumo.json`에 저장합니다.

### 맵 없이 월드 만들기

```java
@Override
public boolean usesMaps() {
    return false;
}

@Override
public CompletableFuture<GameWorld> createWorld(RoundInfo round) {
    return round.worlds()
            .create(creator -> creator.type(WorldType.FLAT).generateStructures(false))
            .thenApply(created -> {
                created.world().setSpawnLocation(0, -60, 0);
                return created;
            });
}
```

- 월드는 반드시 `round.worlds()`로 만듭니다. `Bukkit.createWorld`로 만든 월드는 duel이 지우지 않습니다.
- 1판의 월드는 기본 10초, 다음 판부터는 30초 안에 준비되어야 합니다.
- 맵에서 복사한 월드는 몹 스폰, 시간과 날씨, 랜덤 틱이 꺼져 있습니다. `create`로 만든 월드는 바닐라 게임 규칙 그대로입니다.
- 경기 도중에 `context.worlds()`로 월드를 더 만들 수도 있습니다.

### 사이드바와 탭리스트

`MinigameMatch`에서 구현합니다. `start`가 끝난 직후부터 판이 끝날 때까지 **참가자와 관전자 모두에 대해** 0.5초 간격으로 호출되므로 가볍게 유지합니다. `onReady` 전에도 호출되니, 여기서 쓰는 필드는 생성자에서 초기화합니다. 구현하지 않거나 `null`을 돌려주면 duel 기본 화면이 나옵니다.

```java
@Override
public Sidebar sidebar(Player viewer) {
    return new Sidebar(
            Component.text("마지막 생존", NamedTextColor.RED),
            List.of(
                    Component.empty(),
                    Component.text("남은 인원: " + alive.size() + "명"),
                    Component.text(context.round() + "번째 판")));
}

@Override
public boolean showsHealth() {
    return !hideHealth;
}
```

사이드바 맨 아래에는 duel이 빈 줄과 서버 주소를 붙입니다. 주소와 마지막 빈 줄은 직접 넣지 않습니다. 사이드바는 주소까지 최대 15줄이고, 넘치면 빈 줄부터 빠집니다. 내용만으로 15줄이면 주소가 붙지 않습니다.

탭리스트는 위아래 글만 바꾸거나(`tabHeaderFooter`), 칸 전체를 직접 채울 수 있습니다(`tabLayout`). 다음은 항상 두 팀인 게임의 예입니다.

```java
@Override
public TabLayout tabLayout(Player viewer) {
    return TabLayout.builder(40)
            .slot(0, TabSlot.text(Component.text("1팀", NamedTextColor.RED)))
            .group(TabLayout.slots(1, 19), context.teams().get(0))
            .slot(20, TabSlot.text(Component.text("2팀", NamedTextColor.BLUE)))
            .group(TabLayout.slots(21, 39), context.teams().get(1))
            .build();
}
```

플레이어의 스코어보드는 duel이 관리합니다. `Player#setScoreboard`는 쓰지 않습니다.

### 팀 색

팀 색은 파티 대결에서 고를 수 있으므로 직접 정하지 않고 물어봅니다. 개인전이면 `null`입니다.

```java
private Component teamName(int team) {
    TeamColor color = context.teamColor(team);
    return color == null ? Component.text("개인전") : Component.text(color.name() + " 팀", color.color());
}
```

### 매치 기록

승패는 duel이 저장합니다. 생존 시간이나 킬 수처럼 플레이어마다 남길 기록은 `Minigame`에서 등록하고, 값은 경기 중에 `setStat`으로 넘깁니다. duel API 2.6부터 쓸 수 있으므로 의존성은 `2.6.0-SNAPSHOT`, `api-version`은 `"2.6"` 이상이어야 합니다.

```java
@Override
public List<RoundStat> roundStats() {
    return List.of(
            RoundStat.time("survival_time", "생존 시간"),
            RoundStat.count("kills", "킬"),
            new RoundStat("max_height", "최고 높이", value -> "Y " + Math.round(value)));
}
```

`RoundStat.time`에는 틱을 넘기고, 화면에는 `분:초`로 나옵니다. 다음은 예제의 `eliminate`에 생존 시간을 더한 것입니다. `startedAt`은 `onReady`에서 `Bukkit.getCurrentTick()`으로 정합니다.

```java
private void eliminate(Player player) {
    if (!alive.remove(player.getUniqueId())) return;
    saveSurvivalTime(player.getUniqueId());
    context.world().sendMessage(Component.text(player.getName() + " 탈락!"));
    List<Integer> teams = alive.stream().map(this::teamOf).distinct().toList();
    if (teams.size() <= 1) {
        alive.forEach(this::saveSurvivalTime);
        context.end(teams.isEmpty() ? null : teams.getFirst());
    }
}

private void saveSurvivalTime(UUID uuid) {
    context.setStat(uuid, "survival_time", Bukkit.getCurrentTick() - startedAt);
}
```

- 값은 **`context.end()`를 부르기 전에** 모두 넣습니다. `onEnd`에서 넣은 값은 저장되지 않습니다.
- 모두 나가면 `context.end()`를 부르지 않아도 duel이 판을 끝냅니다. 이때 남길 값은 `onQuit`에서 넣습니다.
- 등록한 순서대로 표시되고, 값을 넣지 않은 기록은 나오지 않습니다. 선승제에서는 판마다 따로 저장됩니다.
- 지난 경기의 값이 키로 남아 있으므로 공개한 뒤에는 **키를 바꾸지 않습니다.** 값의 뜻이나 단위가 달라지면 새 키를 씁니다.

### 보이스챗

| 메서드 | 동작 |
| --- | --- |
| `context.setVoiceEnabled(false)` | 이 경기의 보이스챗을 끕니다. |
| `context.createTeamVoiceGroups(false)` | 팀마다 방을 만듭니다. 목소리는 자기 팀에게만 들립니다. |
| `context.createTeamVoiceGroups(true)` | 팀 방을 만들고, 가까이 있는 다른 팀에게도 들리게 합니다. |
| `context.removeFromVoiceGroup(uuid)` | 이번 판 동안 팀 방에서 뺍니다. |

개인전은 각자가 한 팀이라 `createTeamVoiceGroups(false)`를 부르면 **아무도 서로 듣지 못합니다.** 큐 경기가 개인전인 게임이라면 특히 주의합니다. 팀 방은 다음 판에도 유지됩니다.

탈락한 플레이어는 `removeFromVoiceGroup`으로 빼야 관전하면서 팀원에게 말할 수 없습니다. 보이스챗이 없는 서버에서는 아무 일도 하지 않으므로 따로 확인할 필요가 없습니다.

### 리소스팩

팩 파일은 직접 호스팅하고 주소, SHA-1 해시, UUID를 알려 줍니다. 보내고 지우는 일은 duel이 합니다.

```java
private static final UUID PACK_ID = UUID.fromString("5b0f3c1e-6d0a-4f43-9a55-0c8f4f6f2a10");

@Override
public UUID resourcePackId() {
    return PACK_ID;
}

@Override
public ResourcePackInfo resourcePack() {
    return ResourcePackInfo.resourcePackInfo(
            PACK_ID, URI.create("https://example.com/my-pack-v1.zip"), "da39a3ee5e6b4b0d3255bfef95601890afd80709");
}
```

- `resourcePackId()`도 **꼭 선언합니다.** 로비가 이 값으로 남은 팩을 지웁니다. UUID는 새로 만들어 쓰고, 정한 뒤에는 바꾸지 않습니다.
- `resourcePack()`은 게임 서버에서만, `enable` 다음에 읽습니다.
- 플레이어가 팩을 거절해도 경기는 시작합니다. 적용했는지는 `context.packLoaded(uuid)`로 확인합니다.

### 로비 화면

`queueMenu()`는 큐 화면에서 미니게임을 우클릭하면 열리는 화면입니다.

```java
@Override
public QueueMenu queueMenu() {
    return new QueueMenu("치장 고르기", this::openCosmetics);
}
```

`setupGui()`는 듀얼 신청과 파티 대결의 설정 화면 전체를 직접 그릴 때 씁니다. `options()`로 충분하면 필요 없습니다. 설정이 끝나면 `session.done`, 이전 화면으로 돌아가려면 `session.back`을 부릅니다.

```java
@Override
public SetupGui setupGui() {
    return this::openSetupScreen;
}

abstract void openSetupScreen(Player player, SetupSession session);

void confirm(SetupSession session, int lives) {
    JsonObject settings = session.settings();
    settings.addProperty("lives", lives);
    session.done(session.maps(), session.firstTo(), settings);
}
```

### 명령어와 맵 편집 도구

명령어는 `Addon#registerCommands`에서 Paper의 Brigadier API로 등록합니다. 로비에서는 `AddonContext#openWorld`로 맵의 사본을 열어 플레이어를 보낼 수 있어, 게임 안에서 좌표를 찍는 도구를 만들 때 씁니다. 아래의 `addonContext`는 `enable`에서 받아 필드에 보관한 `AddonContext`입니다. 경기의 `MinigameContext`와 다릅니다.

```java
private void edit(Player player, String mapName) {
    addonContext.openWorld(player, "minigames/last_standing/" + mapName, () -> player.setAllowFlight(false))
            .thenAccept(world -> {
                player.setAllowFlight(true);
                player.getInventory().addItem(new ItemStack(Material.BEACON));
            });
}
```

마지막 인자는 세션이 닫힐 때 호출되므로, 바꾼 플레이어 상태를 여기서 되돌립니다. 안에서 바꾼 블록은 저장되지 않습니다. 위 코드는 흐름만 보여 주며, 잘못된 맵 이름과 원래 비행 상태까지 처리한 예는 스모의 [`ArenaEditor`](https://github.com/LeafPVP/sumo/blob/main/src/main/java/dev/giqnt/leafpvp/sumo/ArenaEditor.java)입니다.

### 그 밖의 기능

- `context.setTargetPing(player, ms)`: 참가자의 핑을 지정한 값까지 올립니다. 낮출 수는 없습니다. 판마다 풀리므로 `onJoin`에서 다시 설정합니다.
- `QueueRule`의 `step(n)`: 8, 16, 24명처럼 일정 단위로만 시작하게 합니다. `restartOnStep()`을 붙이면 시작할 수 있는 인원이 한 단위 오를 때마다 카운트다운을 처음부터 다시 셉니다.

가격, 활성화 여부, 음성 녹음은 로비에서 관리자가 정합니다. 애드온에서 처리하지 않습니다.

## 서버에 올리기

duel 플러그인은 공개되어 있지 않아, 로컬에서는 빌드까지만 확인할 수 있습니다. 실행은 duel이 설치된 서버에서 확인합니다. 아래 명령어는 로비에서 관리자가 입력합니다.

1. 같은 jar를 로비와 모든 게임 서버의 `plugins/pvp-duel/addons/`에 넣고 **서버를 재시작합니다.** 실행 중에 다시 불러오는 기능은 없습니다.
2. 로그에 `Loaded addon 'last-standing' 1.0.0 with minigames [last_standing]`이 나오는지 확인합니다.
3. 맵을 만듭니다. `load`로 연 월드에서 건축한 뒤 저장합니다.

   ```text
   /admin map create minigame last_standing Arena1
   /admin map load minigame last_standing Arena1
   /admin map tp minigame last_standing Arena1
   /admin map save
   /lobby
   /admin map unload minigame last_standing Arena1
   /admin map enable minigame last_standing Arena1
   ```

   `save`는 지금 서 있는 맵을 저장합니다. `unload`는 편집하던 월드를 내리며, 안에 플레이어가 있으면 실패합니다.

4. `/admin minigame last_standing enable`로 미니게임을 켭니다. 새 미니게임과 새 맵은 꺼진 상태로 시작합니다.
5. 경기를 시작합니다. 두 명 이상이 필요합니다.
   - 큐: `/minigame`으로 큐 화면을 열고 미니게임을 클릭합니다.
   - 듀얼 신청: `/duel <플레이어>`
   - 파티 대결: 파티장이 `/party fight`

맵에서 복사한 월드의 스폰은 항상 `0, 64, 0`입니다. 그 주변에 경기장을 만들거나, [맵마다 다른 값](#맵마다-다른-값)처럼 좌표를 파일로 저장합니다.

## 자주 하는 실수

| 증상 | 확인할 것 |
| --- | --- |
| 로그에 `Not loading addon`이 나온다 | 바로 아래 예외에 이유가 있습니다. API 버전, ID 중복, 설정 키 중복, 큐 인원과 `partyRule()`의 충돌이 흔합니다. |
| 로그에 `has other options for minigame`이 나오고 경기가 안 잡힌다 | 로비와 게임 서버의 jar가 다릅니다. 같은 jar로 맞추고 재시작합니다. |
| 로그에 `has not loaded minigame`이 나온다 | 그 게임 서버에 jar가 없거나 애드온을 불러오지 못했습니다. |
| 경기가 시작되지 않거나 다음 판에서 끝나 버린다 | `createWorld`나 `start`에서 예외가 나면 그 판을 만들지 못하고 경기가 중단됩니다. 게임 서버 로그를 확인합니다. |
| 경기가 끝나지 않는다 | `onReady` 같은 나머지 콜백에서 난 예외는 로그에만 남고 경기는 계속됩니다. `failed in onReady` 같은 로그와, 모든 탈락 경로(사망, 퇴장)에서 `context.end()`에 닿는지 확인합니다. |
| 다른 경기의 플레이어까지 영향을 받는다 | 이벤트에서 월드로 경기를 찾지 않았습니다. |
| 결과 화면에서 피해를 입는다 | 경기를 `onEnd`에서 지웠습니다. `WorldUnloadEvent`에서 지웁니다. |
| 다음 판에 이전 판의 아이템이나 효과가 남는다 | `onJoin`에서 초기화하지 않았습니다. |
| 경기가 끝난 뒤에도 작업이 계속 돈다 | `onEnd`에서 스케줄러 작업을 취소하지 않았습니다. |
| `JavaPlugin.getProvidingPlugin`이 실패한다 | 애드온은 플러그인이 아닙니다. `AddonContext#plugin()`을 씁니다. |

공개한 뒤에 바꾸면 안 되는 값은 미니게임 `id()`, `kitItems()`의 아이템 슬롯, `resourcePackId()`입니다.

## 스모 코드 보는 순서

| 파일 | 볼 것 |
| --- | --- |
| [`SumoAddon`](https://github.com/LeafPVP/sumo/blob/main/src/main/java/dev/giqnt/leafpvp/sumo/SumoAddon.java) | 로비와 게임 서버에서 서로 다른 것을 등록하는 방법 |
| [`Sumo`](https://github.com/LeafPVP/sumo/blob/main/src/main/java/dev/giqnt/leafpvp/sumo/Sumo.java) | 선언과 월드별 이벤트 처리 |
| [`SumoMatch`](https://github.com/LeafPVP/sumo/blob/main/src/main/java/dev/giqnt/leafpvp/sumo/SumoMatch.java) | 대기, 카운트다운, 진행, 종료 상태와 탈락 처리 |
| [`ArenaSpec`](https://github.com/LeafPVP/sumo/blob/main/src/main/java/dev/giqnt/leafpvp/sumo/ArenaSpec.java) | 맵별 설정 파일 읽고 쓰기 |
| [`ArenaEditor`](https://github.com/LeafPVP/sumo/blob/main/src/main/java/dev/giqnt/leafpvp/sumo/ArenaEditor.java) | `/sumo edit <맵>`: 게임 안에서 맵 좌표를 정하는 도구 |
