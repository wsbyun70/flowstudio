import { useCallback, useRef } from 'react';
import ReactFlow, {
  Background,
  Controls,
  MiniMap,
  ReactFlowProvider,
  useReactFlow,
  type Edge,
  type Node,
  type NodeChange,
  type EdgeChange,
  type Connection,
} from 'reactflow';
import 'reactflow/dist/style.css';

interface Props {
  nodes: Node[];
  edges: Edge[];
  activeNodeIds: Set<string>;
  errorNodeIds: Set<string>;
  warningNodeIds: Set<string>;
  onNodesChange: (changes: NodeChange[]) => void;
  onEdgesChange: (changes: EdgeChange[]) => void;
  onConnect: (conn: Connection) => void;
  onDropNode: (type: string, displayName: string, position: { x: number; y: number }) => void;
  onSelectNode: (id: string | null, type: string | null) => void;
}

function InnerCanvas(props: Props) {
  const {
    nodes, edges, activeNodeIds, errorNodeIds, warningNodeIds,
    onNodesChange, onEdgesChange, onConnect,
    onDropNode, onSelectNode,
  } = props;

  const wrapperRef = useRef<HTMLDivElement>(null);
  const { screenToFlowPosition } = useReactFlow();

  const onDragOver = useCallback((e: React.DragEvent) => {
    e.preventDefault();
    e.dataTransfer.dropEffect = 'move';
  }, []);

  const onDrop = useCallback((e: React.DragEvent) => {
    e.preventDefault();
    const type = e.dataTransfer.getData('application/flowstudio-node-type');
    const displayName = e.dataTransfer.getData('application/flowstudio-node-display');
    if (!type) return;
    const position = screenToFlowPosition({ x: e.clientX, y: e.clientY });
    onDropNode(type, displayName || type, position);
  }, [screenToFlowPosition, onDropNode]);

  const decorated = nodes.map((n) => {
    const classes: string[] = [];
    if (errorNodeIds.has(n.id)) classes.push('flow-node-error');
    else if (warningNodeIds.has(n.id)) classes.push('flow-node-warning');
    if (activeNodeIds.has(n.id)) classes.push('flow-node-active');
    return { ...n, className: classes.join(' ') };
  });

  return (
    <div className="canvas-wrapper" ref={wrapperRef} onDragOver={onDragOver} onDrop={onDrop}>
      <ReactFlow
        nodes={decorated}
        edges={edges}
        onNodesChange={onNodesChange}
        onEdgesChange={onEdgesChange}
        onConnect={onConnect}
        onNodeClick={(_, node) =>
          onSelectNode(node.id, (node.data as { type?: string })?.type ?? null)
        }
        onPaneClick={() => onSelectNode(null, null)}
        fitView
      >
        <Background />
        <Controls />
        <MiniMap pannable zoomable />
      </ReactFlow>
    </div>
  );
}

export function Canvas(props: Props) {
  return (
    <ReactFlowProvider>
      <InnerCanvas {...props} />
    </ReactFlowProvider>
  );
}
