export interface PortSpec {
  name: string;
  dataType: string;
}

export interface PropertySpec {
  name: string;
  label: string;
  type: string;
  defaultValue: string;
  required?: boolean;
}

export interface NodeSchema {
  category: string;
  inputs: PortSpec[];
  outputs: PortSpec[];
  properties: PropertySpec[];
}

export interface NodeInfo {
  id: string;
  displayName: string;
  schema: NodeSchema;
}

export interface GraphNode {
  id: string;
  type: string;
  position?: { x: number; y: number };
  properties: Record<string, unknown>;
}

export interface GraphEdge {
  id: string;
  source: string;
  sourcePort?: string;
  target: string;
  targetPort?: string;
}

export interface GraphDef {
  id: string;
  name: string;
  version: number;
  owner?: string | null;
  nodes: GraphNode[];
  edges: GraphEdge[];
}

export interface AuthUser {
  username: string;
  roles: string[];
}

export type ExecutionStatus = 'STARTED' | 'COMPLETED' | 'FAILED';

export interface ExecutionEvent {
  graphId: string;
  nodeId: string;
  nodeType: string;
  status: ExecutionStatus;
  input: Record<string, unknown> | null;
  output: Record<string, unknown> | null;
  errorMessage: string | null;
  timestamp: number;
}

export type IssueLevel = 'ERROR' | 'WARNING';

export type IssueCode =
  | 'DUPLICATE_NODE_ID'
  | 'UNKNOWN_NODE_TYPE'
  | 'MISSING_REQUIRED_PROPERTY'
  | 'DANGLING_EDGE'
  | 'CYCLE_DETECTED'
  | 'UNCONNECTED_INPUT'
  | 'UNCONNECTED_OUTPUT'
  | 'GRAPH_EMPTY';

export interface ValidationIssue {
  level: IssueLevel;
  code: IssueCode;
  nodeId: string | null;
  edgeId: string | null;
  message: string;
}

export interface ValidationResult {
  issues: ValidationIssue[];
  valid: boolean;
  errorCount: number;
  warningCount: number;
}
