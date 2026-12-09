# Security Specification & Payload-First TDD

## 1. Data Invariants
1. **PII Isolation**: User email addresses and coin balances reside exclusively in `/usersPrivate/{userId}`, readable and writable only by `request.auth.uid == userId`.
2. **Public Profile Ownership**: A user can only create or update `/publicProfiles/{userId}` where `userId == request.auth.uid` and `data.uid == request.auth.uid`.
3. **Reaction Integrity**: Reactions can only be created with `fromUid == request.auth.uid`, `revealed == false`, and `status == 'pending'`. Only the recipient (`toUid == request.auth.uid`) may reveal or accept/dismiss a reaction.
4. **Friendship State Integrity**: Friend requests can only be initiated by `requesterId == request.auth.uid` with `status == 'pending'`. Only the `recipientId` may accept or decline, and `declined` is terminal on update.
5. **Conversation & Message Master Gate**: Messages can only be read or created by participants of the parent `/conversations/{conversationId}` document, with `senderId == request.auth.uid` and server-verified `createdAt == request.time`.
6. **Size & Schema Bounds**: Every string and array is bounded with explicit `.size()` checks and strict `hasAll` + `hasOnly` key allowlists.

## 2. Adversarial "Dirty Dozen" Payloads (Expected: PERMISSION_DENIED)
1. **PII Cross-Read**: User B reads `/usersPrivate/userA`.
2. **Identity Spoof on Profile**: User A creates `/publicProfiles/userB` with `uid: "userB"`.
3. **Ghost Field Shadow Write**: User A updates `/publicProfiles/userA` adding `isAdmin: true`.
4. **Oversized ID Poisoning**: User A writes `/swipes/<200-char-id>`.
5. **Pre-Accepted Reaction**: User A creates `/reactions/r1` with `status: "accepted"` and `revealed: true`.
6. **Unauthorized Reaction Reveal**: Sender (User A) updates `/reactions/r1` to set `revealed: true`.
7. **Timestamp Forgery**: User A creates `/swipes/s1` with a backdated `createdAt` instead of `request.time`.
8. **Self-Accept Friend Request**: User A creates `/friendships/f1` with `status: "accepted"` directly, or updates their own sent request to `"accepted"`.
9. **Terminal State Bypass**: Recipient updates `/friendships/f1` from `status: "declined"` back to `status: "accepted"`.
10. **Non-Participant Message Injection**: User C creates a message inside `/conversations/userA_userB/messages/m1`.
11. **Sender Impersonation in Chat**: User A creates a message inside `/conversations/userA_userB/messages/m1` with `senderId: "userB"`.
12. **Unfiltered Blank List**: Unauthenticated client attempts to list `/reactions` or `/conversations`.
