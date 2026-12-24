// 设置页：暂不分二级路由，左侧导航切过来直接显示
export default function SettingsPage() {
  return (
    <div className="split-pane">
      <aside className="pane pane-list">
        <div className="pane-title">设置</div>
      </aside>
      <section className="pane pane-detail" />
    </div>
  )
}
