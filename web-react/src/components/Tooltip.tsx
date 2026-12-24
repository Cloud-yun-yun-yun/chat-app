import type { ReactNode } from 'react'

// 类似 Vue el-tooltip 的悬停提示：纯 CSS 实现，鼠标移到 children 上时在右侧显示文字
type TooltipProps = {
  label: string
  children: ReactNode
}

export default function Tooltip({ label, children }: TooltipProps) {
  return (
    <span className="tooltip-wrap">
      {children}
      <span className="tooltip-bubble" role="tooltip">
        {label}
      </span>
    </span>
  )
}
