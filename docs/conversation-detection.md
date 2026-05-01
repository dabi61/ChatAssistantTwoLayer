# Conversation Detection Pipeline

Tài liệu này mô tả phần xử lý hiện tại của Screen Semantic Scanner sau khi scope MVP đã được thu gọn: app chỉ cần xác định màn hình hiện tại có phải là đoạn chat hội thoại 2 người hay không.

## Mục tiêu

Pipeline runtime hiện tại có ba trạng thái output chính qua `scanStatus`:

- `SUPPORTED_DIRECT_CONVERSATION`: màn hình là đoạn chat 1-1 và được hỗ trợ parse.
- `UNSUPPORTED_GROUP_CHAT`: màn hình là group chat nhưng MVP chưa parse nội dung nhóm.
- `NOT_CONVERSATION`: mọi màn hình còn lại, bao gồm website, feed, shopping, form, app settings, trang tin tức, hoặc màn hình có text nhưng không giống hội thoại 2 người.

Với `NOT_CONVERSATION`, app không trả về nội dung text/block chi tiết. Điều này giúp giảm dữ liệu rác, giảm rủi ro privacy, và làm downstream logic đơn giản hơn.

Lưu ý: group chat nhiều người vẫn có `screenType = CONVERSATION`, nhưng `scanStatus = UNSUPPORTED_GROUP_CHAT`. Khi phát hiện group chat, app trả `supportStatus = GROUP_CHAT_IN_DEVELOPMENT` và không xuất blocks/messages/tên người.

## Output Contract

Khi là hội thoại:

```json
{
  "schemaVersion": "conversation_scan_v1",
  "scanStatus": "SUPPORTED_DIRECT_CONVERSATION",
  "reasonCodes": [
    "known_chat_package",
    "left_right_bubble_pattern",
    "direct_conversation_supported"
  ],
  "screenType": "CONVERSATION",
  "confidence": 0.92,
  "packageName": "com.facebook.orca",
  "appName": "Messenger",
  "title": "dabi",
  "blocks": [
    {
      "id": "b1",
      "mergedText": "Cậu có phải là Bình lớp 9a2 không",
      "side": "LEFT",
      "typeHint": "POSSIBLE_MESSAGE"
    }
  ],
  "conversation": {
    "kind": "DIRECT",
    "supportStatus": "SUPPORTED",
    "statusMessage": null,
    "participantCountHint": 2,
    "participants": [
      {
        "name": "dabi",
        "role": "OTHER",
        "source": "TITLE",
        "confidence": 0.72
      }
    ],
    "messages": [
      {
        "sender": "OTHER",
        "type": "TEXT",
        "text": "Cậu có phải là Bình lớp 9a2 không"
      }
    ]
  },
  "webPage": null,
  "privacy": {
    "privacyLevel": "PERSONAL",
    "redacted": false,
    "findings": []
  }
}
```

Khi không phải hội thoại:

```json
{
  "schemaVersion": "conversation_scan_v1",
  "scanStatus": "NOT_CONVERSATION",
  "reasonCodes": [
    "web_or_browser_signal",
    "not_conversation"
  ],
  "screenType": "NOT_CONVERSATION",
  "confidence": 0.8,
  "packageName": "com.android.chrome",
  "appName": "Chrome",
  "title": null,
  "blocks": [],
  "conversation": null,
  "webPage": null,
  "privacy": {
    "privacyLevel": "SAFE",
    "redacted": false,
    "findings": []
  }
}
```

Downstream chỉ cần check:

```kotlin
when (context.scanStatus) {
    ScanStatus.SUPPORTED_DIRECT_CONVERSATION -> handleDirectConversation(context)
    ScanStatus.UNSUPPORTED_GROUP_CHAT -> showGroupInDevelopment()
    ScanStatus.NOT_CONVERSATION -> ignoreScreen()
}
```

Không nên dùng riêng `screenType` để quyết định parser downstream, vì group chat vẫn có `screenType = CONVERSATION` nhưng chưa được hỗ trợ.

Nếu cần biết chat 1-1 hay chat nhóm:

```kotlin
val kind = context.conversation?.kind
val supportStatus = context.conversation?.supportStatus
val participants = context.conversation?.participants.orEmpty()
```

Giá trị có thể là:

- `DIRECT`: hội thoại 1-1.
- `GROUP`: hội thoại nhóm.
- `UNKNOWN`: là chat, nhưng chưa đủ tín hiệu để phân biệt direct/group.

## Runtime Flow

Entry point chính nằm ở `ScanCurrentScreenUseCase`.

1. `AccessibilityNodeCollector` lấy cây `AccessibilityNodeInfo` khi người dùng bấm Scan trên overlay.
2. `NodeNoiseFilter` bỏ bớt node không hữu ích.
3. `VisualBlockGrouper` gom node thành các `ScreenBlock` theo vị trí trực quan.
4. `RuleBasedScreenClassifier` chấm điểm màn hình có giống hội thoại 2 người không.
5. Nếu classifier trả khác `CONVERSATION`, use case short-circuit và trả `NOT_CONVERSATION` với `blocks = []`.
6. Nếu là `CONVERSATION`, pipeline tiếp tục:
   - `ConversationKindDetector` phân biệt `DIRECT`, `GROUP`, hoặc `UNKNOWN`.
   - Nếu là `GROUP`, use case trả trạng thái `GROUP_CHAT_IN_DEVELOPMENT` và dừng parse.
   - `ScreenBlockCleaner` làm sạch block chat.
   - `ConversationParser` parse message.
   - `PrivacyGuard` redact dữ liệu nhạy cảm.
   - `ScreenContextSerializer` xuất JSON.

## Conversation Heuristics

Classifier không dựa vào một dấu hiệu đơn lẻ. Màn hình chỉ được coi là hội thoại khi đủ các pattern chính:

- Package thuộc app chat phổ biến như Messenger, Zalo, WhatsApp, Telegram, Google Messages.
- Có block giống message ở cả hai phía `LEFT` và `RIGHT`.
- Có ít nhất 3 block giống message.
- Các message sắp theo chiều dọc hợp lý.
- Có timestamp/system divider hoặc input bar thì tăng điểm.
- Không có tín hiệu web/browser mạnh, trừ khi package là app chat đã biết.

Điều kiện quan trọng trong code:

```kotlin
val isConversation = score >= 0.72f &&
    hasLeftAndRightMessages &&
    hasEnoughMessages &&
    (!hasWebSignals || isKnownChatPackage)
```

Quy tắc này cố tình nghiêm ngặt để tránh nhận nhầm website/feed thành chat.

## Direct vs Group Chat

Sau khi màn hình được xác nhận là `CONVERSATION`, `ConversationKindDetector` phân loại thêm:

- `DIRECT`: có pattern message hai phía trái/phải, không có tín hiệu nhóm rõ ràng.
- `GROUP`: title có dấu hiệu nhóm, ví dụ `nhóm`, `group`, `thành viên`, hoặc raw message có từ 3 sender prefix khác nhau.
- `UNKNOWN`: là chat nhưng thiếu tín hiệu để kết luận direct/group.

Tên participant chỉ được xuất cho direct chat 1-1:

- `TITLE`: tên lấy từ title/header trên đầu đoạn chat, ví dụ `dabi`.
- Không xuất tên từ prefix tin nhắn.
- Prefix dạng `Bình, nội dung...` chỉ được dùng nội bộ để nhận biết group chat, sau đó bị xoá khỏi message text.

Output direct participant:

```json
{
  "schemaVersion": "conversation_scan_v1",
  "scanStatus": "SUPPORTED_DIRECT_CONVERSATION",
  "reasonCodes": [
    "direct_conversation_supported"
  ],
  "conversation": {
    "kind": "DIRECT",
    "supportStatus": "SUPPORTED",
    "statusMessage": null,
    "participantCountHint": 2,
    "participants": [
      {
        "name": "dabi",
        "role": "OTHER",
        "source": "TITLE",
        "confidence": 0.72
      }
    ],
    "messages": []
  }
}
```

Với group chat, output có dạng:

```json
{
  "schemaVersion": "conversation_scan_v1",
  "scanStatus": "UNSUPPORTED_GROUP_CHAT",
  "reasonCodes": [
    "group_chat_detected",
    "group_chat_not_supported_yet"
  ],
  "screenType": "CONVERSATION",
  "title": null,
  "blocks": [],
  "conversation": {
    "kind": "GROUP",
    "supportStatus": "GROUP_CHAT_IN_DEVELOPMENT",
    "statusMessage": "Tính năng quét nhóm chat đang trong quá trình phát triển",
    "participantCountHint": 3,
    "participants": [],
    "messages": []
  }
}
```

Tên participant là dữ liệu cá nhân. Vì vậy khi `participants` có dữ liệu, `privacy.privacyLevel` tối thiểu là `PERSONAL`. App vẫn không gửi server ở MVP.

MVP chưa hỗ trợ parse group chat. Nếu cần group chat sau này, nên thêm field `senderNameHint` vào `ParsedMessage` và thiết kế lại privacy policy cho danh sách thành viên nhóm.

## Not Conversation Behavior

Các màn hình sau sẽ trả `NOT_CONVERSATION`:

- Chrome hoặc browser page.
- Trang tin tức, web article, shopping page.
- Feed social không có layout chat trái/phải rõ ràng.
- Màn hình chỉ có text một phía.
- Màn hình có nhiều text nhưng không có bubble pattern 2 người.
- Màn hình app khác có button, title, navigation, product, price.

Với các màn này, JSON không chứa text nội dung:

```json
"blocks": [],
"conversation": null,
"webPage": null
```

Đây là hành vi chủ động để không đưa dữ liệu ngoài hội thoại vào downstream.

## Text Cleaning

`TextSanitizer` xử lý các text rác phổ biến trước khi classifier và parser dùng:

- Bỏ hint Accessibility của Messenger như `nhấn đúp để xem ngày giờ gửi/nhận`.
- Bỏ prefix sender khi parse message, ví dụ `Bình, Xin chào` thành `Xin chào`.
- Bỏ các UI-only text như:
  - `Ảnh đại diện`
  - `Chuyển đến tin nhắn mới nhất`
  - `Mở camera`
  - `Mở thư viện ảnh`
  - `Trang chủ`
  - `Mới nhất`
  - `Xem thêm`
  - `Soạn`
- Bỏ text vô nghĩa chỉ gồm dấu câu hoặc ký tự rác.

## Privacy

Nguyên tắc hiện tại:

- Không scan nếu người dùng chưa bấm overlay bubble.
- Không tự động dump cây Accessibility trong `onAccessibilityEvent`.
- Không gửi dữ liệu lên server.
- Với `NOT_CONVERSATION`, không trả nội dung text/block.
- Với direct `CONVERSATION`, `PrivacyGuard` vẫn chạy trước khi xuất JSON cuối.
- Khi `participants` có tên người từ title/header, `privacyLevel` tối thiểu là `PERSONAL`.

Nếu phát hiện dữ liệu nhạy cảm trong hội thoại như OTP, token, password, API key, thẻ ngân hàng, output sẽ được redact và privacy report sẽ nâng mức rủi ro.

## Key Files

- `app/src/main/java/com/example/screensemanticscanner/scanner/ScanCurrentScreenUseCase.kt`
  - Điều phối pipeline scan.
  - Short-circuit `NOT_CONVERSATION`.

- `app/src/main/java/com/example/screensemanticscanner/scanner/RuleBasedScreenClassifier.kt`
  - Chấm điểm và quyết định `CONVERSATION` hoặc `NOT_CONVERSATION`.

- `app/src/main/java/com/example/screensemanticscanner/scanner/TextSanitizer.kt`
  - Làm sạch text rác, UI text, Accessibility hints.

- `app/src/main/java/com/example/screensemanticscanner/scanner/ConversationKindDetector.kt`
  - Phân biệt direct chat và group chat.
  - Direct chat lấy tên người kia từ title/header.
  - Group chat chỉ trả trạng thái đang phát triển.

- `app/src/main/java/com/example/screensemanticscanner/model/ScreenModels.kt`
  - Định nghĩa `ScreenType.CONVERSATION` và `ScreenType.NOT_CONVERSATION`.

- `app/src/main/java/com/example/screensemanticscanner/scanner/ConversationParser.kt`
  - Parse message khi màn hình đã được xác nhận là hội thoại.

## Test Manual

Case Messenger/Zalo:

1. Mở đoạn chat có ít nhất vài tin nhắn từ cả hai phía.
2. Bấm overlay bubble.
3. Chọn Scan.
4. Kết quả kỳ vọng:
   - `scanStatus = "SUPPORTED_DIRECT_CONVERSATION"`.
   - `screenType = "CONVERSATION"`
   - `conversation.messages` có message.
   - `sender` gồm `ME` và `OTHER`.
   - `conversation.participants[0].name` là tên lấy từ title/header trên đầu đoạn chat.
   - `conversation.participants[0].source = "TITLE"`.

Case group chat:

1. Mở nhóm chat có ít nhất vài người nhắn.
2. Scan.
3. Kết quả kỳ vọng:
   - `scanStatus = "UNSUPPORTED_GROUP_CHAT"`.
   - `screenType = "CONVERSATION"`
   - `conversation.kind = "GROUP"` nếu title hoặc sender prefix đủ rõ.
   - `conversation.supportStatus = "GROUP_CHAT_IN_DEVELOPMENT"`.
   - `conversation.statusMessage = "Tính năng quét nhóm chat đang trong quá trình phát triển"`.
   - `blocks = []`.
   - `conversation.messages = []`.
   - `conversation.participants = []`.

Case Chrome/web:

1. Mở một website bất kỳ.
2. Bấm overlay bubble.
3. Chọn Scan.
4. Kết quả kỳ vọng:
   - `scanStatus = "NOT_CONVERSATION"`.
   - `screenType = "NOT_CONVERSATION"`
   - `blocks = []`
   - `conversation = null`
   - `webPage = null`

Case app khác:

1. Mở Shopee, Facebook feed, Settings, hoặc app bất kỳ không phải màn chat.
2. Scan.
3. Kết quả kỳ vọng:
   - `scanStatus = "NOT_CONVERSATION"`.
   - `screenType = "NOT_CONVERSATION"`
   - Không có nội dung text chi tiết trong JSON.

## Build Check

Lệnh kiểm tra hiện dùng:

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug --no-daemon --offline -Pandroid.aapt2FromMavenOverride=/Users/macbook/Library/Android/sdk/build-tools/36.0.0/aapt2
```

Nếu môi trường không cần override `aapt2`, có thể chạy ngắn hơn:

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

## Extension Notes

Nếu sau này muốn hỗ trợ thêm loại màn hình khác, nên thêm schema riêng thay vì làm loãng contract hiện tại.

Ví dụ:

- `SOCIAL_FEED`
- `WEB_PAGE`
- `SHOPPING`
- `FORM`

Nhưng trong MVP hiện tại, downstream nên phụ thuộc vào `scanStatus`:

```text
SUPPORTED_DIRECT_CONVERSATION / UNSUPPORTED_GROUP_CHAT / NOT_CONVERSATION
```

Nếu câu trả lời không chắc chắn là direct chat 1-1, hệ thống nên chọn `NOT_CONVERSATION` hoặc `UNSUPPORTED_GROUP_CHAT` thay vì parse sai.
