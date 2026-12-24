import { useMemo } from 'react'
import { NavLink, Outlet, useNavigate } from 'react-router-dom'
import { pinyin } from 'pinyin-pro'
import { FiUserPlus } from 'react-icons/fi'
import Avatar from '@/components/Avatar'
import type { FriendVO } from '@/types/api'
import type { ActiveChatTarget } from '@/types/chat'
import { saveActiveChat } from '@/utils/activeChat'
import { loadAll, markConversationRead, useMessageStore } from '@/utils/messageStore'

/** 昵称首字母：英文取首字符，中文取拼音首字母，其他归入 '#' */
function getInitial(name?: string | null): string {
  if (!name || !name.trim()) return '#'
  const first = name.trim().charAt(0)
  if (/[A-Za-z]/.test(first)) return first.toUpperCase()
  if (/[\u4e00-\u9fa5]/.test(first)) {
    const py = pinyin(first, { pattern: 'first', toneType: 'none' })
    const ch = (py || '').charAt(0)
    return /[A-Za-z]/.test(ch) ? ch.toUpperCase() : '#'
  }
  return '#'
}

/** 拼音排序键 */
function getSortKey(name?: string | null): string {
  if (!name) return ''
  const py = pinyin(name, { toneType: 'none', type: 'array' })
  return py.join('').toLowerCase()
}

/** 联系人页：中间栏是「新的朋友」+ 按字母排序的好友，右侧栏展示好友申请列表 */
export default function ContactsLayout() {
  const { friends, friendRequestUnread } = useMessageStore()
  const navigate = useNavigate()

  const groups = useMemo(() => {
    const map = new Map<string, FriendVO[]>()
    for (const friend of friends || []) {
      const letter = getInitial(friend.nickname)
      if (!map.has(letter)) map.set(letter, [])
      map.get(letter)!.push(friend)
    }
    return [...map.entries()]
      .map(([letter, list]) => ({
        letter,
        friends: [...list].sort((a, b) => {
          const x = getSortKey(a.nickname)
          const y = getSortKey(b.nickname)
          return x < y ? -1 : x > y ? 1 : 0
        }),
      }))
      .sort((a, b) => {
        if (a.letter === '#' && b.letter !== '#') return 1
        if (b.letter === '#' && a.letter !== '#') return -1
        return a.letter < b.letter ? -1 : 1
      })
  }, [friends])

  // 点击联系人：无具体视图，直接跳转到消息页对应会话的聊天页
  const openFriendChat = (friend: FriendVO) => {
    markConversationRead('USER', friend.friendId)
    const target: ActiveChatTarget = {
      type: 'USER',
      id: friend.friendId,
      nickname: friend.nickname,
      avatar: friend.avatar || '',
    }
    saveActiveChat(target)
    void loadAll()
    navigate('/messages/user', { state: target })
  }

  return (
    <div className="split-pane">
      <aside className="pane pane-list">
        <div className="pane-title">联系人</div>
        <div className="contact-list">
          {/* 新的朋友入口：右侧展示好友申请列表 */}
          <NavLink
            to="/contacts/requests"
            className={({ isActive }) => `new-friend-row${isActive ? ' is-active' : ''}`}
          >
            <span className="new-friend-icon"><FiUserPlus size={20} /></span>
            <span className="contact-name">新的朋友</span>
            {friendRequestUnread > 0 && <span className="new-friend-dot">{friendRequestUnread > 99 ? '99+' : friendRequestUnread}</span>}
          </NavLink>

          {groups.length === 0 ? (
            <div className="empty-tip">暂无好友</div>
          ) : (
            groups.map(({ letter, friends: list }) => (
              <div key={letter}>
                <div className="letter-label">{letter}</div>
                {list.map((friend) => (
                  <button
                    type="button"
                    key={friend.friendId}
                    className="contact-row"
                    onClick={() => openFriendChat(friend)}
                  >
                    <Avatar name={friend.nickname} avatar={friend.avatar} size={38} />
                    <span className="contact-name">{friend.nickname}</span>
                  </button>
                ))}
              </div>
            ))
          )}
        </div>
      </aside>

      <section className="pane pane-detail">
        <Outlet />
      </section>
    </div>
  )
}
