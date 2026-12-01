import { api, unwrapData } from './api';
import {
  CabGroupSummaryDto,
  CabGroupDetailDto,
  CabMemberDto,
  CreateCabRequest,
  JoinCabRequest,
  CabFilterParams,
  LocationSuggestion,
} from '@/types';

export const cabService = {
  async geocodeLocation(query: string): Promise<LocationSuggestion> {
    const res = await api.get('/cabs/geocode', { params: { query } });
    return unwrapData<LocationSuggestion>(res);
  },

  async suggestLocations(query: string, limit = 5): Promise<LocationSuggestion[]> {
    const res = await api.get('/cabs/geocode/suggestions', { params: { query, limit } });
    const data = unwrapData<LocationSuggestion[]>(res);
    return Array.isArray(data) ? data : [];
  },

  async getCabGroups(params?: CabFilterParams): Promise<CabGroupSummaryDto[]> {
    const res = await api.get('/cabs', { params });
    const data = unwrapData<CabGroupSummaryDto[]>(res);
    return Array.isArray(data) ? data : (data as any)?.content || [];
  },

  async getCabGroupById(id: string): Promise<CabGroupDetailDto> {
    const res = await api.get(`/cabs/${id}`);
    return unwrapData<CabGroupDetailDto>(res);
  },

  async createCabGroup(payload: CreateCabRequest): Promise<CabGroupDetailDto> {
    const res = await api.post('/cabs', payload);
    return unwrapData<CabGroupDetailDto>(res);
  },

  async joinCabGroup(cabId: string, payload: JoinCabRequest): Promise<CabMemberDto> {
    const res = await api.post(`/cabs/${cabId}/join`, payload);
    return unwrapData<CabMemberDto>(res);
  },

  async acceptMember(cabId: string, memberId: string): Promise<CabMemberDto> {
    const res = await api.post(`/cabs/${cabId}/members/${memberId}/accept`, {});
    return unwrapData<CabMemberDto>(res);
  },

  async rejectMember(cabId: string, memberId: string): Promise<CabMemberDto> {
    const res = await api.post(`/cabs/${cabId}/members/${memberId}/reject`, {});
    return unwrapData<CabMemberDto>(res);
  },

  async closeCabGroup(cabId: string): Promise<CabGroupDetailDto> {
    const res = await api.patch(`/cabs/${cabId}/close`, {});
    return unwrapData<CabGroupDetailDto>(res);
  },

  async getRideGroupChat(cabId: string): Promise<{ id: string }> {
    const res = await api.get(`/cabs/${cabId}/group-chat`);
    return unwrapData<{ id: string }>(res);
  },

  async initiateCabChat(cabId: string, recipientId?: string): Promise<{ id: string }> {
    const res = await api.post('/chat/conversations', {
      contextType: 'CAB_GROUP',
      contextId: cabId,
      recipientId,
    });
    return unwrapData<{ id: string }>(res);
  },
};
